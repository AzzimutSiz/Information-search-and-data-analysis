package rsscrawler;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class RssCrawlerApp {

    private static final int INTERVAL_SECONDS = 60;
    private static final int WORKER_THREADS = 4;
    private static final int MAX_MESSAGES_PER_ITERATION = 200;

    private final RssFetcher fetcher;
    private final HtmlArticleParser articleParser;
    private final SeenIdsStorage seenIdsStorage;
    private final RssJsonStorage jsonStorage;
    private final ElasticsearchStorage elasticsearchStorage;
    private final RssFeedScheduler scheduler;
    private final RssResultsIndexer resultsIndexer;
    private final RabbitMqBridge rabbitMqBridge;

    public RssCrawlerApp(Path seenIdsPath, Path jsonDirPath) throws IOException {
        this.fetcher = new RssFetcher();
        this.articleParser = new HtmlArticleParser();
        this.seenIdsStorage = new SeenIdsStorage(seenIdsPath);
        this.jsonStorage = new RssJsonStorage(jsonDirPath);
        this.elasticsearchStorage = new ElasticsearchStorage();
        this.rabbitMqBridge = new RabbitMqBridge();
        this.scheduler = new RssFeedScheduler(elasticsearchStorage, rabbitMqBridge);
        this.resultsIndexer = new RssResultsIndexer(elasticsearchStorage, jsonStorage, seenIdsStorage);
    }

    public void run() {
        try {
            seenIdsStorage.load();
        } catch (IOException e) {
            System.err.println("Ошибка чтения файла обработанных ID: " + e.getMessage());
            return;
        }

        printStartupBanner();

        while (true) {
            try {
                runOneIteration();
            } catch (RuntimeException e) {
                System.err.println("Критическая ошибка итерации: " + e.getMessage());
            }

            try {
                TimeUnit.SECONDS.sleep(INTERVAL_SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        closeElasticsearch();
    }

    private void printStartupBanner() {
        System.out.println("RSS-краулер запущен");
        System.out.println("  RSS: " + scheduler.getFeedUrl());
        System.out.println("  Id в очереди задач: " + scheduler.getIdStrategy().description());
        System.out.println("  Id в Elasticsearch: SHA-256(заголовок|дата публикации)");
        System.out.println("  Очередь задач: " + RabbitMqBridge.TASK_QUEUE_NAME);
        System.out.println("  Очередь результатов: " + RabbitMqBridge.RESULT_QUEUE_NAME);
        System.out.println("  Elasticsearch: " + elasticsearchStorage.getServerUrl()
                + " / " + elasticsearchStorage.getIndexName());
        System.out.println("  seen_ids: " + seenIdsStorage.getFilePath().toAbsolutePath());
        System.out.println("  JSON: " + jsonStorage.getOutputDir().toAbsolutePath());
        System.out.println("  Интервал: " + INTERVAL_SECONDS + " сек (Ctrl+C — выход)");
        System.out.println("---");
    }

    private void runOneIteration() {
        long startedAt = System.currentTimeMillis();
        scheduler.planFromFeed();

        System.out.println("[Итерация] Обработка " + RabbitMqBridge.TASK_QUEUE_NAME);
        RabbitMqBridge.ConsumeBatchStats taskStats = consumeQueue(
                true,
                this::decideAckForTask
        );
        printQueueStats("задач", taskStats);

        System.out.println("[Итерация] Обработка " + RabbitMqBridge.RESULT_QUEUE_NAME);
        RabbitMqBridge.ConsumeBatchStats resultStats = consumeQueue(
                false,
                this::decideAckForResult
        );
        printQueueStats("результатов", resultStats);

        long elapsedMs = System.currentTimeMillis() - startedAt;
        System.out.println("[Итерация] Завершена за " + elapsedMs + " мс");
    }

    private RabbitMqBridge.ConsumeBatchStats consumeQueue(
            boolean tasks,
            RabbitMqBridge.TaskProcessor processor
    ) {
        try {
            if (tasks) {
                return rabbitMqBridge.consumeTasksBatch(MAX_MESSAGES_PER_ITERATION, WORKER_THREADS, processor);
            }
            return rabbitMqBridge.consumeResultsBatch(MAX_MESSAGES_PER_ITERATION, WORKER_THREADS, processor);
        } catch (IOException | TimeoutException e) {
            String label = tasks ? "задач" : "результатов";
            System.err.println("Ошибка очереди " + label + ": " + e.getMessage());
            return RabbitMqBridge.ConsumeBatchStats.empty();
        }
    }

    private void printQueueStats(String label, RabbitMqBridge.ConsumeBatchStats stats) {
        if (stats.taken == 0) {
            System.out.println("[Итерация] Сообщений (" + label + ") нет.");
            return;
        }
        System.out.println("[Итерация] " + label + ": взято=" + stats.taken
                + ", ack=" + stats.acked
                + ", requeue=" + stats.requeued
                + ", drop=" + stats.dropped);
    }

    private RabbitMqBridge.AckDecision decideAckForTask(RssItem item) {
        if (!item.hasTitleAndDate()) {
            return RabbitMqBridge.AckDecision.NACK_DROP;
        }
        if (isDocumentAlreadyStored(item)) {
            rememberProcessedId(item);
            return RabbitMqBridge.AckDecision.ACK;
        }

        ProcessOutcome outcome = processTask(item);
        if (outcome == ProcessOutcome.SUCCESS) {
            return RabbitMqBridge.AckDecision.ACK;
        }
        if (outcome == ProcessOutcome.FAIL_DROP) {
            return RabbitMqBridge.AckDecision.NACK_DROP;
        }
        return RabbitMqBridge.AckDecision.NACK_REQUEUE;
    }

    private RabbitMqBridge.AckDecision decideAckForResult(RssItem item) {
        if (!item.hasTitleAndDate()) {
            return RabbitMqBridge.AckDecision.NACK_DROP;
        }

        try {
            resultsIndexer.updateInDatabase(item);
            System.out.println("[Результат] Обновлён в Elasticsearch, id="
                    + RssResultsIndexer.documentIdForStorage(item));
            return RabbitMqBridge.AckDecision.ACK;
        } catch (IOException e) {
            System.err.println("[Результат] Ошибка обновления в базе: " + e.getMessage());
            return RabbitMqBridge.AckDecision.NACK_REQUEUE;
        }
    }

    private ProcessOutcome processTask(RssItem item) {
        RssItem fullItem = buildFullItem(item);
        System.out.println("[Новая публикация]");
        System.out.println(fullItem);

        try {
            rabbitMqBridge.publishResult(fullItem);
        } catch (IOException | TimeoutException e) {
            System.err.println("Ошибка публикации в очередь результатов: " + e.getMessage());
            return ProcessOutcome.FAIL_REQUEUE;
        }

        return ProcessOutcome.SUCCESS;
    }

    private boolean isDocumentAlreadyStored(RssItem item) {
        String documentId = RssResultsIndexer.documentIdForStorage(item);
        if (seenIdsStorage.isSeen(documentId)) {
            return true;
        }
        try {
            if (elasticsearchStorage.documentExists(documentId)) {
                System.out.println("[Пропуск] Уже в Elasticsearch, id=" + documentId);
                return true;
            }
        } catch (IOException e) {
            System.err.println("Не удалось проверить Elasticsearch: " + e.getMessage());
        }
        return false;
    }

    private void rememberProcessedId(RssItem item) {
        String documentId = RssResultsIndexer.documentIdForStorage(item);
        if (seenIdsStorage.isSeen(documentId)) {
            return;
        }
        try {
            seenIdsStorage.addAllAndSave(List.of(documentId));
        } catch (IOException e) {
            System.err.println("Ошибка обновления seen_ids: " + e.getMessage());
        }
    }

    private RssItem buildFullItem(RssItem item) {
        String fullText = null;
        try {
            String html = fetcher.fetch(item.link());
            fullText = articleParser.extractMainText(html);
        } catch (IOException e) {
            System.err.println("Не удалось загрузить страницу: " + item.link() + " | " + e.getMessage());
        } catch (RssFetchException e) {
            System.err.println("HTTP-ошибка страницы: " + item.link() + " | " + e.getMessage());
        }
        return item.withFullText(fullText);
    }

    private void closeElasticsearch() {
        try {
            elasticsearchStorage.close();
        } catch (IOException e) {
            System.err.println("Ошибка закрытия Elasticsearch: " + e.getMessage());
        }
    }

    private enum ProcessOutcome {
        SUCCESS,
        FAIL_REQUEUE,
        FAIL_DROP
    }
}

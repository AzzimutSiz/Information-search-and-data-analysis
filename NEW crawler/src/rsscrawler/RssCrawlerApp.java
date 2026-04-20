package rsscrawler;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class RssCrawlerApp {

    private static final int INTERVAL_SECONDS = 60;
    private static final int WORKER_THREADS = 4;
    private static final int MAX_TASKS_PER_ITERATION = 200;

    private final RssFetcher fetcher;
    private final HtmlArticleParser articleParser;
    private final SeenIdsStorage storage;
    private final RssJsonStorage jsonStorage;
    private final RssTaskQueueSeeder seeder;
    private final RabbitMqBridge rabbitMqBridge;

    public RssCrawlerApp(Path seenIdsPath, Path jsonDirPath) {
        this.fetcher = new RssFetcher();
        this.articleParser = new HtmlArticleParser();
        this.storage = new SeenIdsStorage(seenIdsPath);
        this.jsonStorage = new RssJsonStorage(jsonDirPath);
        this.seeder = new RssTaskQueueSeeder();
        this.rabbitMqBridge = new RabbitMqBridge();
    }

    public void run(boolean seedQueueBeforeRun) {
        try {
            storage.load();
        } catch (IOException e) {
            System.err.println("Ошибка чтения файла обработанных ID: " + e.getMessage());
            return;
        }

        if (seedQueueBeforeRun) {
            seeder.seedFromFeed();
        }

        System.out.println("RSS-краулер запущен. Источник задач: RabbitMQ " + RabbitMqBridge.TASK_QUEUE_NAME);
        System.out.println("Интервал проверки: " + INTERVAL_SECONDS + " сек. Выход: Ctrl+C");
        System.out.println("Пул потоков обработки: " + WORKER_THREADS);
        System.out.println("Файл обработанных ID: " + storage.getFilePath().toAbsolutePath());
        System.out.println("Директория данных (JSON): " + jsonStorage.getFilePath().toAbsolutePath());
        System.out.println("Очередь результатов: " + RabbitMqBridge.RESULT_QUEUE_NAME);
        System.out.println("---");

        while (true) {
            try {
                runOneIteration();
            } catch (RuntimeException e) {
                System.err.println("Критическая ошибка итерации (RabbitMQ/сеть): " + e.getMessage());
            }

            try {
                TimeUnit.SECONDS.sleep(INTERVAL_SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void runOneIteration() {
        long startedAt = System.currentTimeMillis();
        System.out.println("[Итерация] Старт обработки очереди задач.");

        RabbitMqBridge.ConsumeBatchStats stats;
        try {
            stats = rabbitMqBridge.consumeBatchConcurrentlyWithAck(
                    MAX_TASKS_PER_ITERATION,
                    WORKER_THREADS,
                    this::decideAckForTask
            );
        } catch (IOException | TimeoutException e) {
            System.err.println("Ошибка чтения очереди задач: " + e.getMessage());
            return;
        } catch (RuntimeException e) {
            System.err.println("Ошибка RabbitMQ во время consume/ack: " + e.getMessage());
            return;
        }

        if (stats.taken() == 0) {
            System.out.println("[Итерация] Нет задач в очереди " + RabbitMqBridge.TASK_QUEUE_NAME + ".");
            return;
        }

        long elapsedMs = System.currentTimeMillis() - startedAt;
        System.out.println("[Итерация] Взято: " + stats.taken()
                + ", ack: " + stats.acked()
                + ", nack(requeue): " + stats.requeued()
                + ", nack(drop): " + stats.dropped()
                + ", время: " + elapsedMs + " мс.");
    }

    private RabbitMqBridge.AckDecision decideAckForTask(RssItem item) {
        if (item.id() == null || item.id().isBlank()) {
            return RabbitMqBridge.AckDecision.NACK_DROP;
        }
        if (storage.isSeen(item.id())) {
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

    private ProcessOutcome processTask(RssItem item) {
        RssItem fullItem = buildFullItem(item, item.id());
        if (fullItem.id() == null || fullItem.id().isBlank()) {
            return ProcessOutcome.FAIL_DROP;
        }
        if (storage.isSeen(fullItem.id())) {
            return ProcessOutcome.SUCCESS;
        }

        System.out.println("[Новая публикация]");
        System.out.println(fullItem);
        try {
            storage.addAllAndSave(List.of(fullItem.id()));
        } catch (IOException e) {
            System.err.println("Ошибка записи файла обработанных ID: " + e.getMessage());
            return ProcessOutcome.FAIL_REQUEUE;
        }
        try {
            jsonStorage.append(List.of(fullItem));
        } catch (IOException e) {
            System.err.println("Ошибка записи JSON-файла: " + e.getMessage());
            return ProcessOutcome.FAIL_REQUEUE;
        }
        try {
            rabbitMqBridge.publishResult(fullItem);
        } catch (IOException | TimeoutException e) {
            System.err.println("Ошибка записи новости " + fullItem.id()
                    + " в очередь результатов: " + e.getMessage());
            return ProcessOutcome.FAIL_REQUEUE;
        }
        return ProcessOutcome.SUCCESS;
    }

    private enum ProcessOutcome {
        SUCCESS,
        FAIL_REQUEUE,
        FAIL_DROP
    }

    private RssItem buildFullItem(RssItem item, String documentId) {
        String link = item.link();
        String fullText = null;
        try {
            String html = fetcher.fetch(link);
            fullText = articleParser.extractMainText(html);
        } catch (IOException e) {
            System.err.println("Не удалось загрузить страницу публикации: " + link + " | " + e.getMessage());
        } catch (RssFetchException e) {
            System.err.println("Ошибка HTTP при загрузке публикации: " + link + " | " + e.getMessage());
        }

        return new RssItem(
                documentId,
                item.title(),
                item.link(),
                item.pubDate(),
                item.author(),
                fullText
        );
    }

}

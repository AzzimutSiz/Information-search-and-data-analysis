package rsscrawler;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

public class RssFeedScheduler {

    private static final String DEFAULT_FEED_URL = "https://www.vedomosti.ru/rss/news.xml";

    private final String feedUrl;
    private final DocumentIdStrategy idStrategy;
    private final RssFetcher fetcher;
    private final RssParser parser;
    private final RabbitMqBridge rabbitMqBridge;
    private final ElasticsearchStorage elasticsearchStorage;

    public RssFeedScheduler(ElasticsearchStorage elasticsearchStorage, RabbitMqBridge rabbitMqBridge) {
        this.feedUrl = EnvSettings.get("RSS_FEED_URL", DEFAULT_FEED_URL);
        this.idStrategy = DocumentIdStrategy.fromEnv();
        this.elasticsearchStorage = elasticsearchStorage;
        this.rabbitMqBridge = rabbitMqBridge;
        this.fetcher = new RssFetcher();
        this.parser = new RssParser();
    }

    public String getFeedUrl() {
        return feedUrl;
    }

    public DocumentIdStrategy getIdStrategy() {
        return idStrategy;
    }

    public void planFromFeed() {
        List<RssItem> items;
        try {
            items = parser.parse(fetcher.fetch(feedUrl));
        } catch (IOException e) {
            System.err.println("[Планировщик] Не удалось загрузить RSS: " + e.getMessage());
            return;
        } catch (RssFetchException e) {
            System.err.println("[Планировщик] HTTP-ошибка RSS: " + e.getMessage());
            return;
        } catch (RssParseException e) {
            System.err.println("[Планировщик] Ошибка парсинга RSS: " + e.getMessage());
            return;
        }

        Map<String, RssItem> tasks = buildTasksWithIds(items);
        if (tasks.isEmpty()) {
            System.out.println("[Планировщик] Записей для очереди не найдено.");
            return;
        }

        int published = 0;
        int skippedInDatabase = 0;
        try {
            for (RssItem item : tasks.values()) {
                if (documentExistsInElasticsearch(item)) {
                    skippedInDatabase++;
                    continue;
                }
                rabbitMqBridge.publishTask(item);
                published++;
            }
            System.out.println("[Планировщик] RSS: " + feedUrl);
            System.out.println("[Планировщик] Id: " + idStrategy.description());
            System.out.println("[Планировщик] Уже в Elasticsearch: " + skippedInDatabase);
            System.out.println("[Планировщик] В очередь: " + published);
        } catch (IOException | TimeoutException e) {
            System.err.println("[Планировщик] Ошибка RabbitMQ: " + e.getMessage());
        }
    }

    private Map<String, RssItem> buildTasksWithIds(List<RssItem> items) {
        Map<String, RssItem> tasks = new LinkedHashMap<>();
        for (RssItem item : items) {
            if (item.link() == null || item.link().isBlank()) {
                continue;
            }
            String link = item.link().trim();
            String documentId;
            try {
                RssItem source = new RssItem(null, item.title(), link, item.pubDate(), item.author(), null);
                documentId = DocumentIdGenerator.createDocumentId(source, idStrategy);
            } catch (IllegalArgumentException e) {
                System.err.println("[Планировщик] Пропуск: " + e.getMessage() + " | " + link);
                continue;
            }
            tasks.putIfAbsent(documentId, item.withId(documentId));
        }
        return tasks;
    }

    private boolean documentExistsInElasticsearch(RssItem item) {
        try {
            return elasticsearchStorage.documentExists(RssResultsIndexer.documentIdForStorage(item));
        } catch (IOException e) {
            System.err.println("[Планировщик] Проверка Elasticsearch: " + e.getMessage());
            return false;
        }
    }
}

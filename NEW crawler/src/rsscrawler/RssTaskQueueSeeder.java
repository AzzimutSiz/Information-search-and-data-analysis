package rsscrawler;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

public class RssTaskQueueSeeder {

    private static final String FEED_URL = "https://www.vedomosti.ru/rss/news.xml";

    private final RssFetcher fetcher;
    private final RssParser parser;
    private final RabbitMqBridge rabbitMqBridge;

    public RssTaskQueueSeeder() {
        this.fetcher = new RssFetcher();
        this.parser = new RssParser();
        this.rabbitMqBridge = new RabbitMqBridge();
    }

    public void seedFromFeed() {
        List<RssItem> items;
        try {
            String xml = fetcher.fetch(FEED_URL);
            items = parser.parse(xml);
        } catch (IOException e) {
            System.err.println("Не удалось загрузить RSS для seed очереди: " + e.getMessage());
            return;
        } catch (RssFetchException e) {
            System.err.println("HTTP-ошибка при загрузке RSS для seed очереди: " + e.getMessage());
            return;
        } catch (RssParseException e) {
            System.err.println("Ошибка парсинга RSS для seed очереди: " + e.getMessage());
            return;
        }

        Map<String, RssItem> tasks = extractUniqueTasks(items);
        if (tasks.isEmpty()) {
            System.out.println("Ссылки для постановки в очередь не найдены.");
            return;
        }

        try {
            for (RssItem item : tasks.values()) {
                rabbitMqBridge.publishTask(item);
            }
            System.out.println("Очередь задач создана/проверена: " + RabbitMqBridge.TASK_QUEUE_NAME);
            System.out.println("В очередь отправлено ссылок: " + tasks.size());
        } catch (IOException | TimeoutException e) {
            System.err.println("Ошибка работы с RabbitMQ: " + e.getMessage());
        }
    }

    private static Map<String, RssItem> extractUniqueTasks(List<RssItem> items) {
        Map<String, RssItem> tasks = new LinkedHashMap<>();
        for (RssItem item : items) {
            String link = item.link();
            if (link == null || link.isBlank()) {
                continue;
            }
            String normalizedLink = link.trim();
            String documentId = DocumentIdGenerator.createDocumentId(item.pubDate(), normalizedLink);
            tasks.putIfAbsent(documentId, new RssItem(
                    documentId,
                    item.title(),
                    normalizedLink,
                    item.pubDate(),
                    item.author(),
                    null
            ));
        }
        return tasks;
    }
}

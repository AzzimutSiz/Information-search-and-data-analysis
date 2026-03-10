package rsscrawler;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class RssCrawlerApp {

    private static final String FEED_URL = "https://lenta.ru/rss/top7";
    private static final int INTERVAL_SECONDS = 60;

    private final RssFetcher fetcher;
    private final RssParser parser;
    private final SeenLinksStorage storage;
    private final RssJsonStorage jsonStorage;

    public RssCrawlerApp(Path seenLinksPath, Path jsonPath) {
        this.fetcher = new RssFetcher();
        this.parser = new RssParser();
        this.storage = new SeenLinksStorage(seenLinksPath);
        this.jsonStorage = new RssJsonStorage(jsonPath);
    }

    public void run() {
        try {
            storage.load();
        } catch (IOException e) {
            System.err.println("Ошибка чтения файла просмотренных ссылок: " + e.getMessage());
            return;
        }

        System.out.println("RSS-краулер запущен. Лента: " + FEED_URL);
        System.out.println("Интервал проверки: " + INTERVAL_SECONDS + " сек. Выход: Ctrl+C");
        System.out.println("Файл просмотренных ссылок: " + storage.getFilePath().toAbsolutePath());
        System.out.println("Файл данных (JSON): " + jsonStorage.getFilePath().toAbsolutePath());
        System.out.println("---");

        while (true) {
            try {
                runOneIteration();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                System.out.println("Краулер остановлен.");
                break;
            }

            try {
                TimeUnit.SECONDS.sleep(INTERVAL_SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void runOneIteration() throws InterruptedException {
        String xml;
        try {
            xml = fetcher.fetch(FEED_URL);
        } catch (IOException e) {
            System.err.println("Не удалось загрузить ленту (сеть/сайт): " + e.getMessage());
            return;
        } catch (RssFetchException e) {
            System.err.println("Ошибка HTTP: " + e.getMessage());
            return;
        }

        List<RssItem> items;
        try {
            items = parser.parse(xml);
        } catch (RssParseException e) {
            System.err.println("Ошибка разбора XML: " + e.getMessage());
            return;
        }

        List<String> newLinks = new ArrayList<>();
        List<RssItem> newItems = new ArrayList<>();
        for (RssItem item : items) {
            String link = item.link();
            if (link == null || link.isBlank()) {
                continue;
            }
            if (storage.isSeen(link)) {
                continue;
            }
            System.out.println("[Новая публикация]");
            System.out.println(item);
            newLinks.add(link);
            newItems.add(item);
        }

        if (!newLinks.isEmpty()) {
            try {
                storage.addAllAndSave(newLinks);
            } catch (IOException e) {
                System.err.println("Ошибка записи файла просмотренных ссылок: " + e.getMessage());
            }
            try {
                jsonStorage.append(newItems);
            } catch (IOException e) {
                System.err.println("Ошибка записи JSON-файла: " + e.getMessage());
            }
        }
    }
}

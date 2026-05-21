import rsscrawler.RssCrawlerApp;

import java.io.IOException;
import java.nio.file.Path;

public class Main {

    private static final Path SEEN_IDS_PATH = Path.of("seen_ids.txt");
    private static final Path RSS_DATA_DIR = Path.of("rss_data");

    public static void main(String[] args) {
        try {
            new RssCrawlerApp(SEEN_IDS_PATH, RSS_DATA_DIR).run();
        } catch (IOException e) {
            System.err.println("Не удалось запустить краулер: " + e.getMessage());
        }
    }
}

import rsscrawler.RssCrawlerApp;

import java.nio.file.Path;

public class Main {

    public static void main(String[] args) {
        Path seenLinksFile = Path.of("seen_links.txt");
        Path jsonFile = Path.of("rss_data.json");
        RssCrawlerApp app = new RssCrawlerApp(seenLinksFile, jsonFile);
        app.run();
    }
}

import rsscrawler.RssCrawlerApp;
import java.nio.file.Path;

public class Main {

    public static void main(String[] args) {
        boolean seedQueueBeforeRun = args.length > 0 && "seed-queue".equalsIgnoreCase(args[0]);
        Path seenIdsFile = Path.of("seen_ids.txt");
        Path jsonDir = Path.of("rss_data");
        RssCrawlerApp app = new RssCrawlerApp(seenIdsFile, jsonDir);
        app.run(seedQueueBeforeRun);
    }
}

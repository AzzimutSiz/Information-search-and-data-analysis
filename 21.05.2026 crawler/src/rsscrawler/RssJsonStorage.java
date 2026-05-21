package rsscrawler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class RssJsonStorage {

    private final Path outputDir;

    public RssJsonStorage(Path outputDir) {
        this.outputDir = outputDir;
    }

    public Path getOutputDir() {
        return outputDir;
    }

    public void save(RssItem item) throws IOException {
        if (item == null) {
            return;
        }
        String id = item.id();
        if (id == null || id.isBlank()) {
            return;
        }
        Files.createDirectories(outputDir);
        Path itemFile = outputDir.resolve(id + ".json");
        Files.writeString(itemFile, toJson(item) + System.lineSeparator());
    }

    private static String toJson(RssItem item) {
        return "{"
                + "\"id\":" + jsonString(item.id())
                + ",\"title\":" + jsonString(item.title())
                + ",\"link\":" + jsonString(item.link())
                + ",\"pubDate\":" + jsonString(item.pubDate())
                + ",\"author\":" + jsonString(item.author())
                + ",\"fullText\":" + jsonString(item.fullText())
                + "}";
    }

    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + escapeJson(value) + "\"";
    }

    private static String escapeJson(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    sb.append(c);
            }
        }
        return sb.toString();
    }
}

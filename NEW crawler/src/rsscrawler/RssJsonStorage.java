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

    public void append(List<RssItem> items) throws IOException {
        if (items == null || items.isEmpty()) {
            return;
        }
        Files.createDirectories(outputDir);
        for (RssItem item : items) {
            String id = item.id();
            if (id == null || id.isBlank()) {
                continue;
            }
            Path itemFile = outputDir.resolve(id + ".json");
            String json = toJsonLine(item) + "\n";
            Files.writeString(itemFile, json);
        }
    }

    public Path getFilePath() {
        return outputDir;
    }

    private String toJsonLine(RssItem item) {
        return "{"
                + "\"id\":" + jsonString(item.id())
                + ",\"title\":" + jsonString(item.title())
                + ",\"link\":" + jsonString(item.link())
                + ",\"pubDate\":" + jsonString(item.pubDate())
                + ",\"author\":" + jsonString(item.author())
                + ",\"fullText\":" + jsonString(item.fullText())
                + "}";
    }

    private static String jsonString(String s) {
        if (s == null) {
            return "null";
        }
        return "\"" + escapeJson(s) + "\"";
    }

    private static String escapeJson(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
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

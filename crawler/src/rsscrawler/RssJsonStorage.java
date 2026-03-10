package rsscrawler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

public class RssJsonStorage {

    private final Path filePath;

    public RssJsonStorage(Path filePath) {
        this.filePath = filePath;
    }

    public void append(List<RssItem> items) throws IOException {
        if (items == null || items.isEmpty()) {
            return;
        }
        Path parent = filePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        for (RssItem item : items) {
            String line = toJsonLine(item) + "\n";
            Files.writeString(
                    filePath,
                    line,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
        }
    }

    public Path getFilePath() {
        return filePath;
    }

    private String toJsonLine(RssItem item) {
        return "{"
                + "\"title\":" + jsonString(item.title())
                + ",\"link\":" + jsonString(item.link())
                + ",\"pubDate\":" + jsonString(item.pubDate())
                + ",\"author\":" + jsonString(item.author())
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

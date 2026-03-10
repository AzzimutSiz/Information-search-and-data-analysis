package rsscrawler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class SeenLinksStorage {

    private final Path filePath;
    private final Set<String> seenLinks = new HashSet<>();

    public SeenLinksStorage(Path filePath) {
        this.filePath = filePath;
    }

    public void load() throws IOException {
        seenLinks.clear();
        if (!Files.exists(filePath)) {
            return;
        }
        try (Stream<String> lines = Files.lines(filePath)) {
            lines.map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(seenLinks::add);
        }
    }

    public boolean isSeen(String link) {
        return link != null && seenLinks.contains(link.trim());
    }

    public void addAllAndSave(List<String> links) throws IOException {
        if (links == null) {
            return;
        }
        for (String link : links) {
            if (link != null && !link.isBlank()) {
                seenLinks.add(link.trim());
            }
        }
        save();
    }

    public Path getFilePath() {
        return filePath;
    }

    private void save() throws IOException {
        List<String> lines = seenLinks.stream()
                .sorted()
                .collect(Collectors.toList());
        Path parent = filePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(filePath, lines);
    }
}

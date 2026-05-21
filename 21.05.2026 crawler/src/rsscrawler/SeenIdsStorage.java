package rsscrawler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class SeenIdsStorage {

    private final Path filePath;
    private final Set<String> seenIds = new HashSet<>();

    public SeenIdsStorage(Path filePath) {
        this.filePath = filePath;
    }

    public void load() throws IOException {
        seenIds.clear();
        if (!Files.exists(filePath)) {
            return;
        }
        try (Stream<String> lines = Files.lines(filePath)) {
            lines.map(String::trim)
                    .filter(line -> !line.isEmpty())
                    .forEach(seenIds::add);
        }
    }

    public boolean isSeen(String documentId) {
        return documentId != null && seenIds.contains(documentId.trim());
    }

    public void addAllAndSave(List<String> documentIds) throws IOException {
        if (documentIds == null) {
            return;
        }
        for (String documentId : documentIds) {
            if (documentId != null && !documentId.isBlank()) {
                seenIds.add(documentId.trim());
            }
        }
        save();
    }

    public Path getFilePath() {
        return filePath;
    }

    private void save() throws IOException {
        String content = seenIds.stream()
                .sorted()
                .collect(Collectors.joining(System.lineSeparator()));
        if (!content.isEmpty()) {
            content += System.lineSeparator();
        }
        Path parent = filePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(filePath, content);
    }
}

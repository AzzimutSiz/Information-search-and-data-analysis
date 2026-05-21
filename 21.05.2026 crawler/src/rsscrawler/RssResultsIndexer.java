package rsscrawler;

import java.io.IOException;
import java.util.List;

public class RssResultsIndexer {

    private final ElasticsearchStorage elasticsearchStorage;
    private final RssJsonStorage jsonStorage;
    private final SeenIdsStorage seenIdsStorage;

    public RssResultsIndexer(
            ElasticsearchStorage elasticsearchStorage,
            RssJsonStorage jsonStorage,
            SeenIdsStorage seenIdsStorage
    ) {
        this.elasticsearchStorage = elasticsearchStorage;
        this.jsonStorage = jsonStorage;
        this.seenIdsStorage = seenIdsStorage;
    }

    public static String documentIdForStorage(RssItem item) {
        return DocumentIdGenerator.fromTitleAndDate(item.title(), item.pubDate(), item.link());
    }

    public void updateInDatabase(RssItem item) throws IOException {
        RssItem document = item.withId(documentIdForStorage(item));
        elasticsearchStorage.index(document);
        jsonStorage.save(document);
        seenIdsStorage.addAllAndSave(List.of(document.id()));
    }
}

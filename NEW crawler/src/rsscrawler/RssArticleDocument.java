package rsscrawler;

public final class RssArticleDocument {

    private final String id;
    private final String title;
    private final String publishedAt;
    private final String text;
    private final String link;
    private final String author;

    public RssArticleDocument(
            String id,
            String title,
            String publishedAt,
            String text,
            String link,
            String author
    ) {
        this.id = id;
        this.title = title;
        this.publishedAt = publishedAt;
        this.text = text;
        this.link = link;
        this.author = author;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getPublishedAt() {
        return publishedAt;
    }

    public String getText() {
        return text;
    }

    public String getLink() {
        return link;
    }

    public String getAuthor() {
        return author;
    }

    public static RssArticleDocument fromItem(RssItem item) {
        return new RssArticleDocument(
                item.id(),
                item.title(),
                PubDateNormalizer.toIsoOrNull(item.pubDate()),
                item.fullText(),
                item.link(),
                item.author()
        );
    }
}

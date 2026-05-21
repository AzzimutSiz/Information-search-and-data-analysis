package rsscrawler;

public final class RssItem {

    private final String id;
    private final String title;
    private final String link;
    private final String pubDate;
    private final String author;
    private final String fullText;

    public RssItem(String id, String title, String link, String pubDate, String author, String fullText) {
        this.id = id;
        this.title = title;
        this.link = link;
        this.pubDate = pubDate;
        this.author = author;
        this.fullText = fullText;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public String link() {
        return link;
    }

    public String pubDate() {
        return pubDate;
    }

    public String author() {
        return author;
    }

    public String fullText() {
        return fullText;
    }

    public RssItem withId(String newId) {
        return new RssItem(newId, title, link, pubDate, author, fullText);
    }

    public RssItem withFullText(String newFullText) {
        return new RssItem(id, title, link, pubDate, author, newFullText);
    }

    public boolean hasTitleAndDate() {
        return title != null && !title.isBlank() && pubDate != null && !pubDate.isBlank();
    }

    @Override
    public String toString() {
        return String.format(
                "ID: %s%nЗаголовок: %s%nСсылка: %s%nДата: %s%nАвтор: %s%nТекст: %s%n",
                valueOrPlaceholder(id),
                valueOrPlaceholder(title),
                valueOrPlaceholder(link),
                valueOrPlaceholder(pubDate),
                valueOrPlaceholder(author),
                fullText != null && !fullText.isBlank() ? fullText : "(нет)"
        );
    }

    private static String valueOrPlaceholder(String value) {
        return value != null ? value : "(нет)";
    }
}

package rsscrawler;

public final class RssItem {

    private final String title;
    private final String link;
    private final String pubDate;
    private final String author;

    public RssItem(String title, String link, String pubDate, String author) {
        this.title = title;
        this.link = link;
        this.pubDate = pubDate;
        this.author = author;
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

    @Override
    public String toString() {
        return String.format(
                "Заголовок: %s%nСсылка: %s%nДата: %s%nАвтор: %s%n",
                title != null ? title : "(нет)",
                link != null ? link : "(нет)",
                pubDate != null ? pubDate : "(нет)",
                author != null ? author : "(нет)"
        );
    }
}

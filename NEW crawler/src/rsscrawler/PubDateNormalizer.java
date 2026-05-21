package rsscrawler;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

public final class PubDateNormalizer {

    private static final DateTimeFormatter RSS_PUB_DATE =
            DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.ENGLISH);

    private PubDateNormalizer() {
    }

    public static String toIsoOrNull(String pubDate) {
        if (pubDate == null || pubDate.isBlank()) {
            return null;
        }
        try {
            ZonedDateTime zoned = ZonedDateTime.parse(pubDate.trim(), RSS_PUB_DATE);
            return zoned.toInstant().toString();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}

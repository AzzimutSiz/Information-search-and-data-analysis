package rsscrawler;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class DocumentIdGenerator {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private DocumentIdGenerator() {
    }

    public static String createDocumentId(RssItem item, DocumentIdStrategy strategy) {
        if (strategy == DocumentIdStrategy.TITLE_AND_DATE) {
            return fromTitleAndDate(item.title(), item.pubDate(), item.link());
        }
        return fromLink(item.link());
    }

    public static String fromTitleAndDate(String title, String pubDate, String linkFallback) {
        String normalizedTitle = trimToEmpty(title);
        String normalizedDate = trimToEmpty(pubDate);
        if (normalizedTitle.isEmpty() || normalizedDate.isEmpty()) {
            if (linkFallback == null || linkFallback.isBlank()) {
                throw new IllegalArgumentException(
                        "Для id по заголовку и дате нужны title и pubDate (link отсутствует)"
                );
            }
            return fromLink(linkFallback);
        }
        return sha256Hex(normalizedTitle + "|" + normalizedDate);
    }

    public static String fromLink(String link) {
        if (link == null || link.isBlank()) {
            throw new IllegalArgumentException("Для id по ссылке нужен непустой link");
        }
        return sha256Hex(link.trim());
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String sha256Hex(String source) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(source.getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[hash.length * 2];
            for (int i = 0; i < hash.length; i++) {
                int value = hash[i] & 0xff;
                hex[i * 2] = HEX[value >>> 4];
                hex[i * 2 + 1] = HEX[value & 0x0f];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 недоступен", e);
        }
    }
}

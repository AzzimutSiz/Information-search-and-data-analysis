package rsscrawler;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class HtmlArticleParser {

    private static final Pattern ARTICLE_PATTERN =
            Pattern.compile("(?is)<article\\b[^>]*>(.*?)</article>");
    private static final Pattern BODY_PATTERN =
            Pattern.compile("(?is)<body\\b[^>]*>(.*?)</body>");
    private static final Pattern PARAGRAPH_PATTERN =
            Pattern.compile("(?is)<p\\b[^>]*>(.*?)</p>");
    private static final Pattern TAG_PATTERN =
            Pattern.compile("(?is)<[^>]+>");
    private static final Pattern WHITESPACE_PATTERN =
            Pattern.compile("\\s+");
    private static final String[] TAIL_MARKERS = new String[]{
            "Нажимая кнопку «Подписаться»",
            "Сетевое издание Ведомости",
            "Роскомнадзор",
            "Учредитель:",
            "Главный редактор:",
            "Электронная почта:",
            "Телефон:",
            "Сайт использует IP адреса, cookie",
            "Любое использование материалов допускается",
            "не являются офертой",
            "рекомендательные технологии",
            "Все права защищены"
    };

    public String extractMainText(String html) {
        if (html == null || html.isBlank()) {
            return null;
        }

        String content = stripScriptsAndStyles(html);
        content = firstMatchOrDefault(content, ARTICLE_PATTERN, content);
        content = firstMatchOrDefault(content, BODY_PATTERN, content);

        List<String> paragraphs = extractParagraphs(content);
        if (!paragraphs.isEmpty()) {
            return String.join("\n\n", paragraphs);
        }

        String plain = normalizeText(htmlToText(content));
        return plain.isBlank() ? null : plain;
    }

    private static String firstMatchOrDefault(String text, Pattern pattern, String fallback) {
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return fallback;
    }

    private static List<String> extractParagraphs(String html) {
        List<String> result = new ArrayList<>();
        Matcher matcher = PARAGRAPH_PATTERN.matcher(html);
        while (matcher.find()) {
            String paragraph = normalizeText(htmlToText(matcher.group(1)));
            if (!paragraph.isBlank()) {
                if (isBoilerplateParagraph(paragraph)) {
                    break;
                }
                result.add(paragraph);
            }
        }
        return result;
    }

    private static boolean isBoilerplateParagraph(String text) {
        for (String marker : TAIL_MARKERS) {
            if (text.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private static String stripScriptsAndStyles(String html) {
        String noScripts = html.replaceAll("(?is)<script\\b[^>]*>.*?</script>", " ");
        return noScripts.replaceAll("(?is)<style\\b[^>]*>.*?</style>", " ");
    }

    private static String htmlToText(String html) {
        String noTags = TAG_PATTERN.matcher(html).replaceAll(" ");
        return decodeEntities(noTags);
    }

    private static String decodeEntities(String text) {
        return text
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }

    private static String normalizeText(String text) {
        return WHITESPACE_PATTERN.matcher(text).replaceAll(" ").trim();
    }
}

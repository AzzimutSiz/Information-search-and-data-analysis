package rsscrawler;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class RssParser {

    private static final String TAG_ITEM = "item";
    private static final String TAG_TITLE = "title";
    private static final String TAG_LINK = "link";
    private static final String TAG_GUID = "guid";
    private static final String TAG_PDA_LINK = "pdalink";
    private static final String TAG_PUB_DATE = "pubDate";
    private static final String TAG_AUTHOR = "author";
    private static final String TAG_DC_CREATOR = "dc:creator";

    public List<RssItem> parse(String xml) throws RssParseException {
        Document doc;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            doc = builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new RssParseException("Ошибка парсинга XML: " + e.getMessage(), e);
        }

        List<RssItem> items = new ArrayList<>();
        NodeList itemNodes = doc.getElementsByTagName(TAG_ITEM);

        for (int i = 0; i < itemNodes.getLength(); i++) {
            Element item = (Element) itemNodes.item(i);
            String title = firstNonBlankTextContent(item, TAG_TITLE);
            String link = firstNonBlankTextContent(item, TAG_LINK, TAG_GUID, TAG_PDA_LINK);
            String pubDate = firstNonBlankTextContent(item, TAG_PUB_DATE);
            String author = firstNonBlankTextContent(item, TAG_AUTHOR, TAG_DC_CREATOR);

            items.add(new RssItem(
                    null,
                    trimNullable(title),
                    trimNullable(link),
                    trimNullable(pubDate),
                    trimNullable(author),
                    null
            ));
        }
        return items;
    }

    private static String getTextContent(Element parent, String tagName) {
        NodeList list = parent.getElementsByTagName(tagName);
        if (list.getLength() == 0) {
            return null;
        }
        return list.item(0).getTextContent();
    }

    private static String firstNonBlankTextContent(Element parent, String... tagNames) {
        for (String tagName : tagNames) {
            String value = trimNullable(getTextContent(parent, tagName));
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String trimNullable(String s) {
        return s == null ? null : s.trim();
    }
}

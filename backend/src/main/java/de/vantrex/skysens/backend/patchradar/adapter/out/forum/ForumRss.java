package de.vantrex.skysens.backend.patchradar.adapter.out.forum;

import de.vantrex.skysens.backend.patchradar.domain.FeedItem;
import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads a XenForo RSS 2.0 feed. The answer must be an {@code <rss>} document with a {@code <channel>}: anything else
 * (a challenge page, an error page) is a failure, never "no items". Items without a thread id, title, link or date
 * are skipped. DTDs and external entities are off.
 */
final class ForumRss {

    private static final String DC = "http://purl.org/dc/elements/1.1/";
    private static final String CONTENT = "http://purl.org/rss/1.0/modules/content/";
    private static final Pattern GUID = Pattern.compile("^urn:xenforo:thread:(\\d{1,18})$");
    private static final Pattern LINK_ID = Pattern.compile("\\.(\\d{1,18})/?$");

    private static final XMLInputFactory FACTORY = factory();

    private ForumRss() {
    }

    private static XMLInputFactory factory() {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        try {
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        } catch (IllegalArgumentException e) {
            // Not every StAX implementation knows it; SUPPORT_DTD=false already keeps DTDs out.
        }
        return factory;
    }

    /**
     * The feed's items in order.
     *
     * @throws ForumException if the body is not an RSS feed
     */
    static List<FeedItem> parse(InputStream body, PatchSource source) {
        XMLStreamReader xml = null;
        try {
            xml = FACTORY.createXMLStreamReader(body);
            if (xml.nextTag() != XMLStreamConstants.START_ELEMENT || !"rss".equals(xml.getLocalName())) {
                throw new ForumException(source + " feed is not RSS");
            }
            boolean channel = false;
            List<FeedItem> items = new ArrayList<>();
            while (xml.hasNext()) {
                if (xml.next() != XMLStreamConstants.START_ELEMENT) {
                    continue;
                }
                if (xml.getNamespaceURI() == null || xml.getNamespaceURI().isEmpty()) {
                    if ("channel".equals(xml.getLocalName())) {
                        channel = true;
                    } else if ("item".equals(xml.getLocalName())) {
                        FeedItem item = item(xml, source);
                        if (item != null) {
                            items.add(item);
                        }
                    }
                }
            }
            if (!channel) {
                throw new ForumException(source + " feed has no channel");
            }
            return items;
        } catch (XMLStreamException e) {
            throw new ForumException(source + " feed is not readable XML", e);
        } finally {
            if (xml != null) {
                try {
                    xml.close();
                } catch (XMLStreamException e) {
                    // nothing to do
                }
            }
        }
    }

    /** Reads one {@code <item>} (the reader is on its start tag) up to its end tag. */
    private static FeedItem item(XMLStreamReader xml, PatchSource source) throws XMLStreamException {
        String title = null;
        String link = null;
        String guid = null;
        String pubDate = null;
        String creator = null;
        String content = "";
        int depth = 1;
        while (depth > 0 && xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
            } else if (event == XMLStreamConstants.START_ELEMENT) {
                String ns = xml.getNamespaceURI() == null ? "" : xml.getNamespaceURI();
                String name = xml.getLocalName();
                if (ns.isEmpty() && name.equals("title")) {
                    title = xml.getElementText();
                } else if (ns.isEmpty() && name.equals("link")) {
                    link = xml.getElementText();
                } else if (ns.isEmpty() && name.equals("guid")) {
                    guid = xml.getElementText();
                } else if (ns.isEmpty() && name.equals("pubDate")) {
                    pubDate = xml.getElementText();
                } else if (ns.equals(DC) && name.equals("creator")) {
                    creator = xml.getElementText();
                } else if (ns.equals(CONTENT) && name.equals("encoded")) {
                    content = xml.getElementText();
                } else {
                    depth++;
                }
            }
        }
        Long threadId = threadId(guid, link);
        Instant published = date(pubDate);
        if (threadId == null || title == null || title.isBlank() || link == null || published == null) {
            return null;
        }
        return new FeedItem(threadId, source, title.strip(), link.strip(), published,
                creator == null ? "" : creator.strip(), content);
    }

    static Long threadId(String guid, String link) {
        if (guid != null) {
            Matcher m = GUID.matcher(guid.strip());
            if (m.matches()) {
                return Long.parseLong(m.group(1));
            }
        }
        if (link != null) {
            Matcher m = LINK_ID.matcher(link.strip());
            if (m.find()) {
                return Long.parseLong(m.group(1));
            }
        }
        return null;
    }

    private static Instant date(String pubDate) {
        if (pubDate == null) {
            return null;
        }
        try {
            return ZonedDateTime.parse(pubDate.strip(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}

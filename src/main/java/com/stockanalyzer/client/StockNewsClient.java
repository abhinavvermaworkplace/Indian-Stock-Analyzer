package com.stockanalyzer.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class StockNewsClient {

    private static final Logger log = LoggerFactory.getLogger(StockNewsClient.class);
    private static final String GOOGLE_NEWS_BASE_URL = "https://news.google.com";
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private final RestClient restClient;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public StockNewsClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(4));
        factory.setReadTimeout(Duration.ofSeconds(6));

        this.restClient = RestClient.builder()
                .baseUrl(GOOGLE_NEWS_BASE_URL)
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, "Mozilla/5.0")
                .build();
    }

    public List<String> fetchRecentHeadlines(String symbol, int maxItems) {
        if (symbol == null || symbol.isBlank() || maxItems <= 0) {
            return List.of();
        }
        String key = symbol.trim().toUpperCase(Locale.ROOT) + "|" + maxItems;
        CacheEntry cached = cache.get(key);
        Instant now = Instant.now();
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.headlines();
        }

        String query = buildQuery(symbol);
        try {
            String xml = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/rss/search")
                            .queryParam("q", query)
                            .queryParam("hl", "en-IN")
                            .queryParam("gl", "IN")
                            .queryParam("ceid", "IN:en")
                            .build())
                    .retrieve()
                    .body(String.class);

            List<String> headlines = parseRss(xml, maxItems);
            cache.put(key, new CacheEntry(headlines, now.plus(CACHE_TTL)));
            return headlines;
        } catch (Exception ex) {
            log.warn("Unable to fetch recent news for {}: {}", symbol, ex.getMessage());
            return List.of();
        }
    }

    String buildQuery(String symbol) {
        String normalized = symbol.trim().toUpperCase(Locale.ROOT);
        if ("^NSEI".equals(normalized)) {
            return "NIFTY 50 India stock market when:7d";
        }
        if ("^BSESN".equals(normalized)) {
            return "SENSEX India stock market when:7d";
        }
        String base = normalized.replace(".NS", "").replace(".BO", "");
        return base + " NSE stock when:7d";
    }

    List<String> parseRss(String xml, int maxItems) {
        if (xml == null || xml.isBlank() || maxItems <= 0) {
            return List.of();
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            setFeatureIfSupported(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
            setFeatureIfSupported(factory, "http://xml.org/features/external-general-entities", false);
            setFeatureIfSupported(factory, "http://xml.org/features/external-parameter-entities", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            Document doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            NodeList items = doc.getElementsByTagName("item");

            List<String> headlines = new ArrayList<>();
            int limit = Math.min(maxItems, items.getLength());
            for (int i = 0; i < limit; i++) {
                Element item = (Element) items.item(i);
                String title = childText(item, "title");
                if (title == null || title.isBlank()) {
                    continue;
                }
                String formattedDate = formatPubDate(childText(item, "pubDate"));
                headlines.add(formattedDate != null ? title.trim() + " (" + formattedDate + ")" : title.trim());
            }
            return headlines;
        } catch (Exception ex) {
            log.warn("Failed to parse Google News RSS XML: {}", ex.getMessage());
            return List.of();
        }
    }

    private void setFeatureIfSupported(DocumentBuilderFactory factory, String feature, boolean value) {
        try {
            factory.setFeature(feature, value);
        } catch (Exception ignored) {
            // Feature not supported by this XML parser implementation
        }
    }

    private String childText(Element parent, String tagName) {
        NodeList nodes = parent.getElementsByTagName(tagName);
        if (nodes.getLength() == 0) {
            return null;
        }
        return nodes.item(0).getTextContent();
    }

    private String formatPubDate(String pubDate) {
        if (pubDate == null || pubDate.isBlank()) {
            return null;
        }
        try {
            return ZonedDateTime.parse(pubDate.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).format(SHORT_DATE);
        } catch (Exception ignored) {
            return null;
        }
    }

    private record CacheEntry(List<String> headlines, Instant expiresAt) {}
}

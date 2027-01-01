package com.stockanalyzer.client;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StockNewsClientTest {

    private final StockNewsClient client = new StockNewsClient();

    @Test
    void buildsCleanQueryForNseBseAndIndexSymbols() {
        assertThat(client.buildQuery("SUNPHARMA.NS")).isEqualTo("SUNPHARMA NSE stock when:7d");
        assertThat(client.buildQuery("TCS.BO")).isEqualTo("TCS NSE stock when:7d");
        assertThat(client.buildQuery("^NSEI")).isEqualTo("NIFTY 50 India stock market when:7d");
    }

    @Test
    void parsesTopHeadlinesWithFormattedDates() {
        String rss = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Sun Pharma reports strong Q3 growth - Mint</title>
                      <pubDate>Fri, 01 Jan 2027 08:56:00 GMT</pubDate>
                    </item>
                    <item>
                      <title>Pharma stocks lead Nifty rally - ET Markets</title>
                      <pubDate>Thu, 31 Dec 2026 05:19:23 GMT</pubDate>
                    </item>
                    <item>
                      <title>Third headline ignored when limit is 2</title>
                      <pubDate>Wed, 30 Dec 2026 05:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<String> headlines = client.parseRss(rss, 2);

        assertThat(headlines).containsExactly(
                "Sun Pharma reports strong Q3 growth - Mint (01 Jan 2027)",
                "Pharma stocks lead Nifty rally - ET Markets (31 Dec 2026)"
        );
    }

    @Test
    void returnsEmptyListOnMalformedXml() {
        assertThat(client.parseRss("<broken><xml", 3)).isEmpty();
    }
}

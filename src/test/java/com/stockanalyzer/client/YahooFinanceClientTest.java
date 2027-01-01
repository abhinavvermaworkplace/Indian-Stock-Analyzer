package com.stockanalyzer.client;

import com.stockanalyzer.client.dto.YahooChartResponse;
import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.exception.InvalidTickerException;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.Timeframe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class YahooFinanceClientTest {

    private YahooFinanceClient client;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.YahooProperties(
                        "https://query1.finance.yahoo.com",
                        "https://query2.finance.yahoo.com",
                        "TestAgent", 1000, 1000, "1y", "5d", "15m", 300, 60
                ),
                new AppProperties.RiskProperties(1.5, 2.0, 3.0, 4.0, 1.5, 70.0, 30.0, 78.0)
        );
        RestClient stubClient = RestClient.builder().baseUrl("http://localhost").build();
        client = new YahooFinanceClient(stubClient, stubClient, properties);
    }

    @Test
    void mapsResponseFiltersNullCandlesAndSortsChronologically() {
        var meta = new YahooChartResponse.Meta("INR", "RELIANCE.NS", "NSI", 1295.50, 1735700000L);
        var quote = new YahooChartResponse.Quote(
                Arrays.asList(1280.0, null, 1270.0),
                Arrays.asList(1290.0, null, 1285.0),
                Arrays.asList(1275.0, null, 1265.0),
                Arrays.asList(1288.0, null, 1280.0),
                Arrays.asList(2_000_000L, null, 1_500_000L)
        );
        var result = new YahooChartResponse.Result(
                meta,
                List.of(1735680000L, 1735600000L, 1735500000L),
                new YahooChartResponse.Indicators(List.of(quote))
        );
        var response = new YahooChartResponse(new YahooChartResponse.Chart(List.of(result), null));

        MarketDataSnapshot snapshot = client.mapResponse("RELIANCE.NS", Timeframe.D1, response);

        assertThat(snapshot.symbol()).isEqualTo("RELIANCE.NS");
        assertThat(snapshot.currency()).isEqualTo("INR");
        assertThat(snapshot.currentPrice()).isEqualTo(1295.50);
        assertThat(snapshot.candles()).hasSize(2);
        assertThat(snapshot.candles().get(0).timestamp())
                .isBefore(snapshot.candles().get(1).timestamp());
    }

    @Test
    void throwsInvalidTickerOnYahooNotFoundError() {
        var error = new YahooChartResponse.YahooError("Not Found", "No data found, symbol may be delisted");
        var response = new YahooChartResponse(new YahooChartResponse.Chart(null, error));

        assertThatThrownBy(() -> client.mapResponse("FAKE.NS", Timeframe.D1, response))
                .isInstanceOf(InvalidTickerException.class)
                .hasMessageContaining("FAKE.NS");
    }
}

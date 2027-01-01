package com.stockanalyzer.client;

import com.stockanalyzer.client.dto.YahooChartResponse;
import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.exception.ExternalApiException;
import com.stockanalyzer.exception.InsufficientDataException;
import com.stockanalyzer.exception.InvalidTickerException;
import com.stockanalyzer.exception.RateLimitExceededException;
import com.stockanalyzer.model.Candle;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.Timeframe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class YahooFinanceClient implements MarketDataClient {

    private static final Logger log = LoggerFactory.getLogger(YahooFinanceClient.class);

    private final RestClient primaryClient;
    private final RestClient fallbackClient;
    private final AppProperties properties;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public YahooFinanceClient(
            @Qualifier("yahooPrimaryRestClient") RestClient primaryClient,
            @Qualifier("yahooFallbackRestClient") RestClient fallbackClient,
            AppProperties properties) {
        this.primaryClient = primaryClient;
        this.fallbackClient = fallbackClient;
        this.properties = properties;
    }

    @Override
    public MarketDataSnapshot fetchDailyHistory(String symbol) {
        return fetchChart(
                symbol,
                properties.yahoo().dailyRange(),
                Timeframe.D1,
                properties.yahoo().dailyCacheTtlSeconds()
        );
    }

    @Override
    public MarketDataSnapshot fetchIntradayHistory(String symbol, Timeframe interval) {
        if (interval == Timeframe.D1) {
            return fetchDailyHistory(symbol);
        }
        return fetchChart(
                symbol,
                properties.yahoo().intradayRange(),
                interval,
                properties.yahoo().intradayCacheTtlSeconds()
        );
    }

    private MarketDataSnapshot fetchChart(String symbol, String range, Timeframe timeframe, long ttlSeconds) {
        String cacheKey = symbol + "|" + range + "|" + timeframe.getCode();
        CacheEntry cached = cache.get(cacheKey);
        Instant now = Instant.now();
        if (cached != null && now.isBefore(cached.expiresAt())) {
            log.debug("Cache hit for {}", cacheKey);
            return cached.snapshot();
        }

        YahooChartResponse response = executeWithFallback(symbol, range, timeframe.getCode());
        MarketDataSnapshot snapshot = mapResponse(symbol, timeframe, response);

        cache.put(cacheKey, new CacheEntry(snapshot, now.plusSeconds(ttlSeconds)));
        return snapshot;
    }

    private YahooChartResponse executeWithFallback(String symbol, String range, String interval) {
        try {
            return callChartEndpoint(primaryClient, symbol, range, interval);
        } catch (InvalidTickerException | RateLimitExceededException ex) {
            throw ex;
        } catch (ExternalApiException primaryFailure) {
            log.warn("Primary Yahoo endpoint failed for {} ({}): {}. Retrying fallback host.",
                    symbol, interval, primaryFailure.getMessage());
            return callChartEndpoint(fallbackClient, symbol, range, interval);
        }
    }

    private YahooChartResponse callChartEndpoint(RestClient client, String symbol, String range, String interval) {
        try {
            YahooChartResponse body = client.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v8/finance/chart/{symbol}")
                            .queryParam("range", range)
                            .queryParam("interval", interval)
                            .queryParam("includePrePost", "false")
                            .build(symbol))
                    .retrieve()
                    .body(YahooChartResponse.class);

            if (body == null || body.chart() == null) {
                throw new ExternalApiException("Received empty response from Yahoo Finance for " + symbol);
            }
            return body;
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            if (statusCode == HttpStatus.NOT_FOUND.value()) {
                throw new InvalidTickerException(
                        "Ticker '" + symbol + "' was not found. Use NSE/BSE suffixes such as RELIANCE.NS or TCS.BO."
                );
            }
            if (statusCode == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw new RateLimitExceededException(
                        "Yahoo Finance rate limit reached. Please retry after a short delay."
                );
            }
            throw new ExternalApiException(
                    "Yahoo Finance returned HTTP " + statusCode + " for " + symbol, ex
            );
        } catch (RestClientException ex) {
            throw new ExternalApiException("Failed to fetch market data from Yahoo Finance for " + symbol, ex);
        }
    }

    MarketDataSnapshot mapResponse(String symbol, Timeframe timeframe, YahooChartResponse response) {
        if (response.chart().error() != null) {
            String description = response.chart().error().description();
            String code = response.chart().error().code();
            if ("Not Found".equalsIgnoreCase(code)
                    || (description != null && description.toLowerCase().contains("no data found"))) {
                throw new InvalidTickerException(
                        "Ticker '" + symbol + "' has no available data on Yahoo Finance: " + description
                );
            }
            throw new ExternalApiException("Yahoo Finance error for " + symbol + ": " + description);
        }

        List<YahooChartResponse.Result> results = response.chart().result();
        if (results == null || results.isEmpty()) {
            throw new InvalidTickerException(
                    "No chart results returned for ticker '" + symbol + "'. Verify it is listed on NSE (.NS) or BSE (.BO)."
            );
        }

        YahooChartResponse.Result result = results.get(0);
        YahooChartResponse.Meta meta = result.meta();
        List<Candle> candles = extractCandles(result);

        if (candles.isEmpty()) {
            throw new InsufficientDataException("No valid OHLC candlestick bars found for " + symbol);
        }

        double currentPrice = (meta != null && meta.regularMarketPrice() != null && meta.regularMarketPrice() > 0)
                ? meta.regularMarketPrice()
                : candles.get(candles.size() - 1).close();

        Instant marketTime = (meta != null && meta.regularMarketTime() != null)
                ? Instant.ofEpochSecond(meta.regularMarketTime())
                : candles.get(candles.size() - 1).timestamp();

        String currency = (meta != null && meta.currency() != null) ? meta.currency() : "INR";
        String exchangeName = (meta != null && meta.exchangeName() != null) ? meta.exchangeName() : "NSE";

        return new MarketDataSnapshot(symbol, currency, exchangeName, timeframe, currentPrice, marketTime, candles);
    }

    private List<Candle> extractCandles(YahooChartResponse.Result result) {
        List<Long> timestamps = result.timestamp();
        if (timestamps == null || result.indicators() == null
                || result.indicators().quote() == null || result.indicators().quote().isEmpty()) {
            return List.of();
        }

        YahooChartResponse.Quote quote = result.indicators().quote().get(0);
        if (quote.open() == null || quote.high() == null || quote.low() == null || quote.close() == null) {
            return List.of();
        }

        // TreeMap deduplicates identical timestamps and keeps bars strictly ascending for ta4j.
        Map<Instant, Candle> ordered = new TreeMap<>(Comparator.naturalOrder());
        int count = timestamps.size();

        for (int i = 0; i < count; i++) {
            Long ts = timestamps.get(i);
            Double open = valueAt(quote.open(), i);
            Double high = valueAt(quote.high(), i);
            Double low = valueAt(quote.low(), i);
            Double close = valueAt(quote.close(), i);
            Long volume = valueAt(quote.volume(), i);

            if (ts == null || open == null || high == null || low == null || close == null) {
                continue;
            }
            if (open <= 0 || high <= 0 || low <= 0 || close <= 0 || high < low) {
                continue;
            }

            Instant instant = Instant.ofEpochSecond(ts);
            long safeVolume = (volume != null && volume >= 0) ? volume : 0L;
            ordered.put(instant, new Candle(instant, open, high, low, close, safeVolume));
        }

        return new ArrayList<>(ordered.values());
    }

    private <T> T valueAt(List<T> list, int index) {
        if (list == null || index < 0 || index >= list.size()) {
            return null;
        }
        return list.get(index);
    }

    private record CacheEntry(MarketDataSnapshot snapshot, Instant expiresAt) {}
}

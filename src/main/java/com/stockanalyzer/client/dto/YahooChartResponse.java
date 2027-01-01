package com.stockanalyzer.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record YahooChartResponse(Chart chart) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Chart(
            List<Result> result,
            YahooError error
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record YahooError(
            String code,
            String description
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(
            Meta meta,
            List<Long> timestamp,
            Indicators indicators
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Meta(
            String currency,
            String symbol,
            String exchangeName,
            Double regularMarketPrice,
            Long regularMarketTime
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Indicators(List<Quote> quote) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Quote(
            List<Double> open,
            List<Double> high,
            List<Double> low,
            List<Double> close,
            List<Long> volume
    ) {}
}

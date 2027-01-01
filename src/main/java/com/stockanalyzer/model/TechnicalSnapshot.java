package com.stockanalyzer.model;

import java.util.List;

public record TechnicalSnapshot(
        String symbol,
        Timeframe timeframe,
        double latestClose,
        int barCount,
        List<IndicatorSignal> signals,
        double rsi14,
        double macdLine,
        double macdSignalLine,
        double macdHistogram,
        SignalDirection macdDirection,
        double ema9,
        double ema21,
        SignalDirection emaCrossoverDirection,
        Double sma20,
        Double sma50,
        Double sma200,
        double atr14,
        double atrPercent,
        double volumeRatio,
        boolean volumeSpike,
        double adx14,
        double plusDi14,
        double minusDi14
) {
    public IndicatorSignal findSignal(String name) {
        return signals.stream()
                .filter(s -> s.name().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }
}

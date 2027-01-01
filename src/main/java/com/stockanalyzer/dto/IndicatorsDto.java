package com.stockanalyzer.dto;

public record IndicatorsDto(
        double rsi14,
        String macdSignal,
        String emaCrossover,
        double volumeRatio,
        double atr14,
        double atrPercent,
        Double sma20,
        Double sma50,
        Double sma200,
        double ema9,
        double ema21,
        double macdLine,
        double macdSignalLine,
        double macdHistogram,
        String intradayTrend,
        double adx14
) {}

package com.stockanalyzer.intraday.dto;

import java.util.List;

public record IntradayPickItemDto(
        int rank,
        String symbol,
        IntradayAction action,
        int confidence,
        double rankScore,
        double currentPrice,
        double vwap,
        String orbStatus,
        double volumeRatio,
        double entryPrice,
        double stopLoss,
        double target1,
        double target2,
        int quantity,
        double maxRiskAmount,
        double estimatedCharges,
        List<String> why,
        List<String> recentNews
) {}

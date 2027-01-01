package com.stockanalyzer.intraday.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record IntradayAnalysisResponse(
        String symbol,
        String interval,
        String marketStatus,
        String sessionPhase,
        String niftyIntradayTrend,
        IntradayAction action,
        int confidence,
        double currentPrice,
        double vwap,
        String orbStatus,
        Double orbHigh,
        Double orbLow,
        double rsi14,
        double intradayAtr14,
        double volumeRatio,
        @JsonInclude(JsonInclude.Include.ALWAYS)
        Double entryPrice,
        double stopLoss,
        double target1,
        double target2,
        int quantity,
        double maxRiskAmount,
        double estimatedCharges,
        String autoSquareOffNote,
        List<String> why,
        List<String> recentNews
) {}

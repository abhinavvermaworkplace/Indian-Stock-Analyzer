package com.stockanalyzer.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.stockanalyzer.model.TradeAction;

import java.util.List;

public record CompactAnalysisResponse(
        String symbol,
        String marketStatus,
        String niftyTrend,
        TradeAction action,
        int confidence,
        double adx14,
        String winRate,
        double currentPrice,
        @JsonInclude(JsonInclude.Include.ALWAYS)
        Double entryPrice,
        double stopLoss,
        double target1,
        double target2,
        int quantity,
        double maxRiskAmount,
        List<String> why,
        List<String> recentNews
) {}

package com.stockanalyzer.dto;

import java.time.Instant;
import java.util.List;

public record AnalysisResponse(
        String symbol,
        String exchange,
        String currency,
        String marketStatus,
        String niftyTrend,
        Instant timestamp,
        double currentPrice,
        String intradayTimeframe,
        DecisionDto decision,
        TradePlanDto tradePlan,
        IndicatorsDto indicators,
        BacktestDto backtest,
        ScenarioPlanDto scenarios,
        List<String> recentNews,
        String riskNotes
) {}

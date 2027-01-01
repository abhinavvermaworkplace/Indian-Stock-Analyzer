package com.stockanalyzer.dto;

import com.stockanalyzer.model.TradeAction;

import java.util.List;

public record SwingPickItemDto(
        int rank,
        String symbol,
        TradeAction action,
        int confidence,
        double rankScore,
        double adx14,
        String winRate,
        double currentPrice,
        double entryPrice,
        double stopLoss,
        double target1,
        double target2,
        int quantity,
        double capitalRequired,
        double maxRiskAmount,
        List<String> why,
        List<String> recentNews
) {}

package com.stockanalyzer.dto;

public record TradePlanDto(
        double entryPrice,
        double stopLoss,
        double target1,
        double target2,
        String riskRewardRatio,
        int recommendedQuantity,
        double maxRiskAmount,
        double capitalRequired,
        double estimatedLossAtStop
) {}

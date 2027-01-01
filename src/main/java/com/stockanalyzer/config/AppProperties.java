package com.stockanalyzer.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "stock-analyzer")
public record AppProperties(
        YahooProperties yahoo,
        RiskProperties risk
) {
    public record YahooProperties(
            String primaryBaseUrl,
            String fallbackBaseUrl,
            String userAgent,
            int connectTimeoutMs,
            int readTimeoutMs,
            String dailyRange,
            String intradayRange,
            String defaultIntradayInterval,
            long dailyCacheTtlSeconds,
            long intradayCacheTtlSeconds
    ) {}

    public record RiskProperties(
            double atrStopLossMultiplier,
            double primaryRiskReward,
            double secondaryRiskReward,
            double highVolatilityAtrPct,
            double volumeSpikeThreshold,
            double rsiOverbought,
            double rsiOversold,
            double rsiExtremeOverbought
    ) {}
}

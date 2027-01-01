package com.stockanalyzer.model;

import java.time.Instant;
import java.util.List;

public record MarketDataSnapshot(
        String symbol,
        String currency,
        String exchangeName,
        Timeframe timeframe,
        double currentPrice,
        Instant marketTimestamp,
        List<Candle> candles
) {}

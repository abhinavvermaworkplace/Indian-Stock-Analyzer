package com.stockanalyzer.model;

import java.util.List;
import java.util.Map;

/**
 * Output of a single modular indicator strategy.
 * score ranges from -1.0 (strongly bearish) to +1.0 (strongly bullish).
 */
public record IndicatorSignal(
        String name,
        SignalDirection direction,
        double score,
        double weight,
        String summary,
        Map<String, Object> metrics,
        List<String> warnings
) {}

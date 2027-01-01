package com.stockanalyzer.model;

import com.stockanalyzer.exception.InvalidTickerException;

import java.time.Duration;
import java.util.Arrays;

public enum Timeframe {
    M5("5m", Duration.ofMinutes(5)),
    M15("15m", Duration.ofMinutes(15)),
    D1("1d", Duration.ofDays(1));

    private final String code;
    private final Duration barDuration;

    Timeframe(String code, Duration barDuration) {
        this.code = code;
        this.barDuration = barDuration;
    }

    public String getCode() {
        return code;
    }

    public Duration getBarDuration() {
        return barDuration;
    }

    public static Timeframe fromIntradayCode(String value, Timeframe fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String normalized = value.trim().toLowerCase();
        return Arrays.stream(values())
                .filter(tf -> tf != D1 && tf.code.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new InvalidTickerException(
                        "Unsupported intraday interval '" + value + "'. Supported values: 5m, 15m"
                ));
    }
}

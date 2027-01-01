package com.stockanalyzer.intraday.service;

import com.stockanalyzer.model.Candle;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.service.TechnicalAnalysisEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class IntradayIndicatorServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private IntradayIndicatorService service;

    @BeforeEach
    void setUp() {
        service = new IntradayIndicatorService(new TechnicalAnalysisEngine(List.of()));
    }

    @Test
    void computesSessionVwapAndBullishOrbBreakout() {
        List<Candle> candles = new ArrayList<>();
        // Previous day filler bars to meet minimum 30 bars
        ZonedDateTime prevStart = ZonedDateTime.of(2026, 12, 31, 9, 15, 0, 0, IST);
        for (int i = 0; i < 25; i++) {
            candles.add(new Candle(prevStart.plusMinutes(i * 15L).toInstant(), 100, 101, 99, 100, 10_000));
        }

        // Latest session: ORB (09:15-09:30) high=102, low=99.5, then breakout up to 106
        ZonedDateTime todayStart = ZonedDateTime.of(2027, 1, 1, 9, 15, 0, 0, IST);
        candles.add(new Candle(todayStart.toInstant(), 100, 102, 99.5, 101.5, 50_000));
        candles.add(new Candle(todayStart.plusMinutes(15).toInstant(), 101.5, 103, 101, 102.5, 60_000));
        candles.add(new Candle(todayStart.plusMinutes(30).toInstant(), 102.5, 104.5, 102, 104, 70_000));
        candles.add(new Candle(todayStart.plusMinutes(45).toInstant(), 104, 105.5, 103.5, 105, 80_000));
        candles.add(new Candle(todayStart.plusMinutes(60).toInstant(), 105, 106.5, 104.5, 106, 150_000));

        MarketDataSnapshot data = new MarketDataSnapshot(
                "SBIN.NS", "INR", "NSI", Timeframe.M15, 106.0, Instant.now(), candles);

        IntradayIndicatorService.IntradayMetrics metrics = service.compute(data);

        assertThat(metrics.orbHigh()).isEqualTo(102.0);
        assertThat(metrics.orbLow()).isEqualTo(99.5);
        assertThat(metrics.orbStatus()).isEqualTo("BULLISH_BREAKOUT");
        assertThat(metrics.vwap()).isGreaterThan(100.0).isLessThan(106.0);
        assertThat(metrics.sessionBarCount()).isEqualTo(5);
        assertThat(metrics.atr14()).isPositive();
    }
}

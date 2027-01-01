package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.exception.InsufficientDataException;
import com.stockanalyzer.model.Candle;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.strategy.AdxTrendStrengthStrategy;
import com.stockanalyzer.strategy.AtrVolatilityStrategy;
import com.stockanalyzer.strategy.MacdTrendStrategy;
import com.stockanalyzer.strategy.MovingAverageStrategy;
import com.stockanalyzer.strategy.RsiMomentumStrategy;
import com.stockanalyzer.strategy.VolumeConfirmationStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TechnicalAnalysisEngineTest {

    private TechnicalAnalysisEngine engine;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.YahooProperties("", "", "", 1000, 1000, "1y", "5d", "15m", 300, 60),
                new AppProperties.RiskProperties(1.5, 2.0, 3.0, 4.0, 1.5, 70.0, 30.0, 78.0)
        );
        engine = new TechnicalAnalysisEngine(List.of(
                new MovingAverageStrategy(),
                new RsiMomentumStrategy(properties),
                new MacdTrendStrategy(),
                new AtrVolatilityStrategy(properties),
                new VolumeConfirmationStrategy(properties),
                new AdxTrendStrengthStrategy()
        ));
    }

    @Test
    void computesAllIndicatorsAndDetectsVolumeSpikeOnUptrend() {
        List<Candle> candles = new ArrayList<>();
        Instant start = Instant.parse("2026-01-01T09:15:00Z");
        double price = 1000.0;

        for (int i = 0; i < 220; i++) {
            double open = price;
            double close = price + 2.0 + (i % 3 == 0 ? 1.0 : -0.5);
            double high = Math.max(open, close) + 3.0;
            double low = Math.min(open, close) - 2.0;
            long volume = (i == 219) ? 3_000_000L : 1_000_000L;
            candles.add(new Candle(start.plus(i, ChronoUnit.DAYS), open, high, low, close, volume));
            price = close;
        }

        MarketDataSnapshot data = new MarketDataSnapshot(
                "RELIANCE.NS", "INR", "NSI", Timeframe.D1, price,
                candles.get(candles.size() - 1).timestamp(), candles
        );

        TechnicalSnapshot snapshot = engine.analyze(data);

        assertThat(snapshot.signals()).hasSize(6);
        assertThat(snapshot.adx14()).isPositive();
        assertThat(snapshot.sma20()).isNotNull();
        assertThat(snapshot.sma50()).isNotNull();
        assertThat(snapshot.sma200()).isNotNull();
        assertThat(snapshot.ema9()).isGreaterThan(snapshot.ema21());
        assertThat(snapshot.emaCrossoverDirection()).isEqualTo(SignalDirection.BULLISH);
        assertThat(snapshot.macdDirection()).isEqualTo(SignalDirection.BULLISH);
        assertThat(snapshot.atr14()).isPositive();
        assertThat(snapshot.volumeRatio()).isCloseTo(3.0, org.assertj.core.data.Offset.offset(0.01));
        assertThat(snapshot.volumeSpike()).isTrue();
    }

    @Test
    void throwsWhenInsufficientBarsProvided() {
        List<Candle> candles = new ArrayList<>();
        Instant start = Instant.parse("2026-01-01T09:15:00Z");
        for (int i = 0; i < 15; i++) {
            candles.add(new Candle(start.plus(i, ChronoUnit.DAYS), 100, 102, 99, 101, 100_000));
        }

        MarketDataSnapshot data = new MarketDataSnapshot(
                "TCS.NS", "INR", "NSI", Timeframe.D1, 101.0, start, candles
        );

        assertThatThrownBy(() -> engine.analyze(data))
                .isInstanceOf(InsufficientDataException.class)
                .hasMessageContaining("Insufficient historical data");
    }
}

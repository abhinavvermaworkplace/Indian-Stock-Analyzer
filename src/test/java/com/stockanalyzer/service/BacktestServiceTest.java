package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.BacktestDto;
import com.stockanalyzer.model.Candle;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.Timeframe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BacktestServiceTest {

    private BacktestService backtestService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.YahooProperties("", "", "", 1000, 1000, "1y", "5d", "15m", 300, 60),
                new AppProperties.RiskProperties(1.5, 2.0, 3.0, 4.0, 1.5, 70.0, 30.0, 78.0)
        );
        TechnicalAnalysisEngine engine = new TechnicalAnalysisEngine(List.of());
        backtestService = new BacktestService(engine, properties);
    }

    @Test
    void returnsEmptyResultWhenTooFewBars() {
        List<Candle> candles = new ArrayList<>();
        Instant start = Instant.parse("2026-01-01T09:15:00Z");
        for (int i = 0; i < 20; i++) {
            candles.add(new Candle(start.plus(i, ChronoUnit.DAYS), 100, 102, 99, 101, 100_000));
        }
        var data = new MarketDataSnapshot("TEST.NS", "INR", "NSI", Timeframe.D1, 101.0, start, candles);

        BacktestDto result = backtestService.runBacktest(data);

        assertThat(result.totalTrades()).isZero();
        assertThat(result.winRatePercent()).isNull();
    }

    @Test
    void simulatesTradesOnSteadyUptrend() {
        List<Candle> candles = new ArrayList<>();
        Instant start = Instant.parse("2026-01-01T09:15:00Z");
        double price = 1000.0;
        for (int i = 0; i < 220; i++) {
            double open = price;
            // Realistic swing cycle: 18 bars up, 10 bars pullback -> generates clean EMA/MACD setups
            int phase = i % 28;
            double delta = (phase < 18) ? 4.5 : -5.5;
            double close = price + delta;
            double high = Math.max(open, close) + 3.0;
            double low = Math.min(open, close) - 3.0;
            candles.add(new Candle(start.plus(i, ChronoUnit.DAYS), open, high, low, close, 1_000_000L));
            price = close;
        }
        var data = new MarketDataSnapshot("TREND.NS", "INR", "NSI", Timeframe.D1, price, start, candles);

        BacktestDto result = backtestService.runBacktest(data);

        assertThat(result.totalTrades()).isGreaterThan(0);
        assertThat(result.wins() + result.losses()).isEqualTo(result.totalTrades());
        assertThat(result.winRatePercent()).isBetween(0.0, 100.0);
    }
}

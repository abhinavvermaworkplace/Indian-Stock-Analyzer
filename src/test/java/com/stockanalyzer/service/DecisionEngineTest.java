package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.model.TradeAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DecisionEngineTest {

    private DecisionEngine decisionEngine;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.YahooProperties("", "", "", 1000, 1000, "1y", "5d", "15m", 300, 60),
                new AppProperties.RiskProperties(1.5, 2.0, 3.0, 4.0, 1.5, 70.0, 30.0, 78.0)
        );
        decisionEngine = new DecisionEngine(properties);
    }

    @Test
    void producesStrongBuyWhenDailyAndIntradayAlignBullish() {
        TechnicalSnapshot daily = snapshotWithSignals(List.of(
                signal("MOVING_AVERAGES", SignalDirection.BULLISH, 0.8, 0.30),
                signal("MACD_TREND", SignalDirection.BULLISH, 0.7, 0.25),
                signal("RSI_MOMENTUM", SignalDirection.BULLISH, 0.6, 0.20),
                signal("VOLUME_CONFIRMATION", SignalDirection.BULLISH, 0.7, 0.15),
                signal("ATR_VOLATILITY", SignalDirection.BULLISH, 0.2, 0.10)
        ), 58.0, 1.8, SignalDirection.BULLISH, 1200.0, 1100.0);

        TechnicalSnapshot intraday = snapshotWithSignals(List.of(), 60.0, 0.5, SignalDirection.BULLISH, 1200.0, null);

        var eval = decisionEngine.evaluate(daily, intraday);

        assertThat(eval.decision().status()).isEqualTo(TradeAction.STRONG_BUY);
        assertThat(eval.decision().confidenceScore()).isGreaterThanOrEqualTo(75);
        assertThat(eval.intradayTrend()).isEqualTo(SignalDirection.BULLISH);
    }

    @Test
    void downgradesStrongBuyWhenRsiIsExtremelyOverbought() {
        TechnicalSnapshot daily = snapshotWithSignals(List.of(
                signal("MOVING_AVERAGES", SignalDirection.BULLISH, 0.9, 0.30),
                signal("MACD_TREND", SignalDirection.BULLISH, 0.9, 0.25),
                signal("RSI_MOMENTUM", SignalDirection.BEARISH, 0.2, 0.20),
                signal("VOLUME_CONFIRMATION", SignalDirection.BULLISH, 0.8, 0.15),
                signal("ATR_VOLATILITY", SignalDirection.BULLISH, 0.3, 0.10)
        ), 82.0, 1.5, SignalDirection.BULLISH, 1200.0, 1000.0);

        var eval = decisionEngine.evaluate(daily, null);

        assertThat(eval.decision().status()).isEqualTo(TradeAction.BUY);
        assertThat(eval.decision().rationale()).anyMatch(r -> r.contains("extreme RSI"));
    }

    @Test
    void penalizesAndCapsStrongBuyWhenNiftyIsBearish() {
        TechnicalSnapshot daily = snapshotWithSignals(List.of(
                signal("MOVING_AVERAGES", SignalDirection.BULLISH, 0.8, 0.30),
                signal("MACD_TREND", SignalDirection.BULLISH, 0.7, 0.25),
                signal("RSI_MOMENTUM", SignalDirection.BULLISH, 0.6, 0.20),
                signal("VOLUME_CONFIRMATION", SignalDirection.BULLISH, 0.7, 0.15),
                signal("ATR_VOLATILITY", SignalDirection.BULLISH, 0.2, 0.10)
        ), 58.0, 1.8, SignalDirection.BULLISH, 1200.0, 1100.0);

        var neutralEval = decisionEngine.evaluate(daily, null, SignalDirection.NEUTRAL);
        var bearishEval = decisionEngine.evaluate(daily, null, SignalDirection.BEARISH);

        assertThat(bearishEval.decision().confidenceScore())
                .isLessThan(neutralEval.decision().confidenceScore());
        assertThat(bearishEval.decision().status()).isNotEqualTo(TradeAction.STRONG_BUY);
        assertThat(bearishEval.decision().rationale())
                .anyMatch(r -> r.contains("NIFTY 50 broad market trend is bearish"));
    }

    @Test
    void producesAvoidWhenAllSignalsBearish() {
        TechnicalSnapshot daily = snapshotWithSignals(List.of(
                signal("MOVING_AVERAGES", SignalDirection.BEARISH, -0.9, 0.30),
                signal("MACD_TREND", SignalDirection.BEARISH, -0.8, 0.25),
                signal("RSI_MOMENTUM", SignalDirection.BEARISH, -0.6, 0.20),
                signal("VOLUME_CONFIRMATION", SignalDirection.BEARISH, -0.7, 0.15),
                signal("ATR_VOLATILITY", SignalDirection.BEARISH, -0.4, 0.10)
        ), 34.0, 4.2, SignalDirection.BEARISH, 900.0, 1050.0);

        var eval = decisionEngine.evaluate(daily, null);

        assertThat(eval.decision().status()).isEqualTo(TradeAction.AVOID);
        assertThat(eval.decision().confidenceScore()).isLessThan(30);
    }

    private IndicatorSignal signal(String name, SignalDirection dir, double score, double weight) {
        return new IndicatorSignal(name, dir, score, weight, name + " summary", Map.of(), List.of());
    }

    private TechnicalSnapshot snapshotWithSignals(
            List<IndicatorSignal> signals,
            double rsi,
            double atrPct,
            SignalDirection dir,
            double close,
            Double sma200) {
        return new TechnicalSnapshot(
                "RELIANCE.NS", Timeframe.D1, close, 200, signals,
                rsi, 1.0, 0.5, 0.5, dir,
                close + 2, close - 2, dir,
                close, close, sma200,
                close * (atrPct / 100.0), atrPct, 1.2, false, 28.0, 24.0, 12.0
        );
    }
}

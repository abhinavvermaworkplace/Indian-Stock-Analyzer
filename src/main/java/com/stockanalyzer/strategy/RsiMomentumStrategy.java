package com.stockanalyzer.strategy;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.RSIIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(2)
public class RsiMomentumStrategy implements IndicatorStrategy {

    public static final String NAME = "RSI_MOMENTUM";

    private final AppProperties properties;

    public RsiMomentumStrategy(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public IndicatorSignal analyze(BarSeries series) {
        int end = series.getEndIndex();
        ClosePriceIndicator close = new ClosePriceIndicator(series);
        RSIIndicator rsiIndicator = new RSIIndicator(close, 14);
        double rsi = rsiIndicator.getValue(end).doubleValue();
        double prevRsi = end > 0 ? rsiIndicator.getValue(end - 1).doubleValue() : rsi;
        boolean rising = rsi >= prevRsi;

        double overbought = properties.risk().rsiOverbought();
        double oversold = properties.risk().rsiOversold();
        double extremeOverbought = properties.risk().rsiExtremeOverbought();

        double score;
        SignalDirection direction;
        String summary;
        List<String> warnings = new ArrayList<>();

        if (rsi >= extremeOverbought) {
            score = -0.35;
            direction = SignalDirection.BEARISH;
            summary = String.format(Locale.US, "RSI (14) at %.1f is severely overbought (>%.0f)", rsi, extremeOverbought);
            warnings.add(String.format(Locale.US, "RSI at %.1f signals extreme overbought risk of pullback", rsi));
        } else if (rsi >= overbought) {
            score = -0.10;
            direction = SignalDirection.NEUTRAL;
            summary = String.format(Locale.US, "RSI (14) at %.1f is overbought (>%.0f) - watch for exhaustion", rsi, overbought);
            warnings.add(String.format(Locale.US, "RSI at %.1f is in overbought territory (>%.0f)", rsi, overbought));
        } else if (rsi >= 50.0) {
            score = rising ? 0.70 : 0.45;
            direction = SignalDirection.BULLISH;
            summary = String.format(Locale.US, "RSI (14) at %.1f shows healthy bullish momentum (%s)", rsi, rising ? "rising" : "easing");
        } else if (rsi >= 40.0) {
            score = rising ? 0.35 : -0.15;
            direction = rising ? SignalDirection.BULLISH : SignalDirection.NEUTRAL;
            summary = String.format(Locale.US, "RSI (14) at %.1f is in neutral zone (%s)", rsi, rising ? "recovering" : "softening");
        } else if (rsi > oversold) {
            score = rising ? -0.15 : -0.55;
            direction = rising ? SignalDirection.NEUTRAL : SignalDirection.BEARISH;
            summary = String.format(Locale.US, "RSI (14) at %.1f shows weak momentum (%s)", rsi, rising ? "stabilizing" : "falling");
        } else {
            // Oversold (<30): potential reversal if turning up, still fragile if falling
            score = rising ? 0.25 : -0.45;
            direction = rising ? SignalDirection.BULLISH : SignalDirection.BEARISH;
            summary = String.format(Locale.US, "RSI (14) at %.1f is oversold (<%.0f) - %s",
                    rsi, oversold, rising ? "watch for mean-reversion bounce" : "selling pressure persists");
            warnings.add(String.format(Locale.US, "RSI at %.1f is oversold (<%.0f); wait for reversal confirmation", rsi, oversold));
        }

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("rsi14", rsi);
        metrics.put("previousRsi14", prevRsi);
        metrics.put("rising", rising);

        return new IndicatorSignal(NAME, direction, score, 0.20, summary, metrics, warnings);
    }
}

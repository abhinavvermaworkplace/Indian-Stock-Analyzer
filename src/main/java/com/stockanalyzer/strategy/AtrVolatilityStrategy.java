package com.stockanalyzer.strategy;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.ATRIndicator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(4)
public class AtrVolatilityStrategy implements IndicatorStrategy {

    public static final String NAME = "ATR_VOLATILITY";

    private final AppProperties properties;

    public AtrVolatilityStrategy(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public IndicatorSignal analyze(BarSeries series) {
        int end = series.getEndIndex();
        double price = series.getBar(end).getClosePrice().doubleValue();
        double atr = new ATRIndicator(series, 14).getValue(end).doubleValue();
        double atrPct = price > 0 ? (atr / price) * 100.0 : 0.0;
        double highVolThreshold = properties.risk().highVolatilityAtrPct();

        double score;
        SignalDirection direction;
        String summary;
        List<String> warnings = new ArrayList<>();

        if (atrPct >= highVolThreshold) {
            score = -0.45;
            direction = SignalDirection.BEARISH;
            summary = String.format(Locale.US, "High volatility: ATR (14) is %.2f (%.2f%% of price)", atr, atrPct);
            warnings.add(String.format(Locale.US,
                    "Elevated volatility (ATR %.2f%% >= %.1f%%) increases stop-loss risk", atrPct, highVolThreshold));
        } else if (atrPct >= highVolThreshold * 0.65) {
            score = 0.0;
            direction = SignalDirection.NEUTRAL;
            summary = String.format(Locale.US, "Moderate volatility: ATR (14) is %.2f (%.2f%% of price)", atr, atrPct);
        } else {
            score = 0.25;
            direction = SignalDirection.BULLISH;
            summary = String.format(Locale.US, "Controlled volatility: ATR (14) is %.2f (%.2f%% of price)", atr, atrPct);
        }

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("atr14", atr);
        metrics.put("atrPercent", atrPct);

        return new IndicatorSignal(NAME, direction, score, 0.10, summary, metrics, warnings);
    }
}

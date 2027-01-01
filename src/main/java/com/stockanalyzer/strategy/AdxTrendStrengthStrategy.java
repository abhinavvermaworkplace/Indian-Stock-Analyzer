package com.stockanalyzer.strategy;

import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.adx.ADXIndicator;
import org.ta4j.core.indicators.adx.MinusDIIndicator;
import org.ta4j.core.indicators.adx.PlusDIIndicator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(6)
public class AdxTrendStrengthStrategy implements IndicatorStrategy {

    public static final String NAME = "ADX_TREND_STRENGTH";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public IndicatorSignal analyze(BarSeries series) {
        int end = series.getEndIndex();
        double adx = new ADXIndicator(series, 14).getValue(end).doubleValue();
        double plusDi = new PlusDIIndicator(series, 14).getValue(end).doubleValue();
        double minusDi = new MinusDIIndicator(series, 14).getValue(end).doubleValue();

        if (Double.isNaN(adx) || Double.isInfinite(adx)) {
            adx = 0.0;
        }
        if (Double.isNaN(plusDi) || Double.isInfinite(plusDi)) {
            plusDi = 0.0;
        }
        if (Double.isNaN(minusDi) || Double.isInfinite(minusDi)) {
            minusDi = 0.0;
        }

        double score;
        SignalDirection direction;
        String summary;
        List<String> warnings = new ArrayList<>();

        if (adx >= 25.0) {
            if (plusDi >= minusDi) {
                score = adx >= 35.0 ? 0.70 : 0.50;
                direction = SignalDirection.BULLISH;
                summary = String.format(Locale.US,
                        "Strong uptrend: ADX (14) at %.1f (+DI %.1f > -DI %.1f)", adx, plusDi, minusDi);
            } else {
                score = adx >= 35.0 ? -0.70 : -0.50;
                direction = SignalDirection.BEARISH;
                summary = String.format(Locale.US,
                        "Strong downtrend: ADX (14) at %.1f (-DI %.1f > +DI %.1f)", adx, minusDi, plusDi);
            }
        } else if (adx >= 20.0) {
            direction = plusDi >= minusDi ? SignalDirection.NEUTRAL : SignalDirection.BEARISH;
            score = plusDi >= minusDi ? 0.15 : -0.15;
            summary = String.format(Locale.US,
                    "Developing trend: ADX (14) at %.1f (+DI %.1f vs -DI %.1f)", adx, plusDi, minusDi);
        } else {
            score = -0.15;
            direction = SignalDirection.NEUTRAL;
            summary = String.format(Locale.US,
                    "Weak/sideways market: ADX (14) at %.1f (<20) - choppy signals likely", adx);
            warnings.add(String.format(Locale.US,
                    "Sideways market (ADX %.1f < 20) increases EMA/MACD whipsaw risk", adx));
        }

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("adx14", adx);
        metrics.put("plusDi14", plusDi);
        metrics.put("minusDi14", minusDi);

        return new IndicatorSignal(NAME, direction, score, 0.10, summary, metrics, warnings);
    }
}

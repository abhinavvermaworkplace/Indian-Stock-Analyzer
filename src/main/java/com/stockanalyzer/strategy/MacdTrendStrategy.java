package com.stockanalyzer.strategy;

import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.MACDIndicator;
import org.ta4j.core.indicators.averages.EMAIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(3)
public class MacdTrendStrategy implements IndicatorStrategy {

    public static final String NAME = "MACD_TREND";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public IndicatorSignal analyze(BarSeries series) {
        int end = series.getEndIndex();
        ClosePriceIndicator close = new ClosePriceIndicator(series);
        MACDIndicator macdIndicator = new MACDIndicator(close, 12, 26);
        EMAIndicator signalIndicator = new EMAIndicator(macdIndicator, 9);

        double macd = macdIndicator.getValue(end).doubleValue();
        double signal = signalIndicator.getValue(end).doubleValue();
        double histogram = macd - signal;

        double prevMacd = end > 0 ? macdIndicator.getValue(end - 1).doubleValue() : macd;
        double prevSignal = end > 0 ? signalIndicator.getValue(end - 1).doubleValue() : signal;
        double prevHistogram = prevMacd - prevSignal;

        boolean freshBullishCross = prevMacd <= prevSignal && macd > signal;
        boolean freshBearishCross = prevMacd >= prevSignal && macd < signal;
        boolean histExpandingUp = histogram > prevHistogram;

        double score;
        SignalDirection direction;
        String summary;
        List<String> warnings = new ArrayList<>();

        if (freshBullishCross) {
            score = 0.90;
            direction = SignalDirection.BULLISH;
            summary = String.format(Locale.US, "MACD (%.2f) freshly crossed above signal line (%.2f)", macd, signal);
        } else if (freshBearishCross) {
            score = -0.90;
            direction = SignalDirection.BEARISH;
            summary = String.format(Locale.US, "MACD (%.2f) freshly crossed below signal line (%.2f)", macd, signal);
            warnings.add("Fresh bearish MACD crossover detected");
        } else if (macd > signal) {
            score = histExpandingUp ? 0.65 : 0.35;
            direction = SignalDirection.BULLISH;
            summary = String.format(Locale.US, "MACD (%.2f) above signal (%.2f), histogram %.2f (%s)",
                    macd, signal, histogram, histExpandingUp ? "expanding" : "narrowing");
            if (!histExpandingUp) {
                warnings.add("MACD histogram is narrowing - upside momentum may be slowing");
            }
        } else {
            score = histExpandingUp ? -0.30 : -0.65;
            direction = SignalDirection.BEARISH;
            summary = String.format(Locale.US, "MACD (%.2f) below signal (%.2f), histogram %.2f (%s)",
                    macd, signal, histogram, histExpandingUp ? "recovering" : "weakening");
        }

        if (macd > 0 && signal > 0) {
            score = Math.min(1.0, score + 0.10);
        } else if (macd < 0 && signal < 0) {
            score = Math.max(-1.0, score - 0.10);
        }

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("macdLine", macd);
        metrics.put("macdSignalLine", signal);
        metrics.put("macdHistogram", histogram);
        metrics.put("macdDirection", direction.name());

        return new IndicatorSignal(NAME, direction, score, 0.25, summary, metrics, warnings);
    }
}

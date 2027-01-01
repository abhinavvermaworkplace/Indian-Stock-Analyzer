package com.stockanalyzer.strategy;

import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.averages.EMAIndicator;
import org.ta4j.core.indicators.averages.SMAIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(1)
public class MovingAverageStrategy implements IndicatorStrategy {

    public static final String NAME = "MOVING_AVERAGES";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public IndicatorSignal analyze(BarSeries series) {
        int end = series.getEndIndex();
        int count = series.getBarCount();
        ClosePriceIndicator close = new ClosePriceIndicator(series);
        double price = close.getValue(end).doubleValue();

        EMAIndicator ema9Ind = new EMAIndicator(close, 9);
        EMAIndicator ema21Ind = new EMAIndicator(close, 21);
        double ema9 = ema9Ind.getValue(end).doubleValue();
        double ema21 = ema21Ind.getValue(end).doubleValue();
        double prevEma9 = end > 0 ? ema9Ind.getValue(end - 1).doubleValue() : ema9;
        double prevEma21 = end > 0 ? ema21Ind.getValue(end - 1).doubleValue() : ema21;

        Double sma20 = count >= 20 ? new SMAIndicator(close, 20).getValue(end).doubleValue() : null;
        Double sma50 = count >= 50 ? new SMAIndicator(close, 50).getValue(end).doubleValue() : null;
        Double sma200 = count >= 200 ? new SMAIndicator(close, 200).getValue(end).doubleValue() : null;

        boolean freshBullishCross = prevEma9 <= prevEma21 && ema9 > ema21;
        boolean freshBearishCross = prevEma9 >= prevEma21 && ema9 < ema21;
        boolean emaBullish = ema9 > ema21;

        double score = 0.0;
        List<String> notes = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (freshBullishCross) {
            score += 0.45;
            notes.add(String.format(Locale.US, "EMA 9 (%.2f) freshly crossed above EMA 21 (%.2f)", ema9, ema21));
        } else if (freshBearishCross) {
            score -= 0.45;
            notes.add(String.format(Locale.US, "EMA 9 (%.2f) freshly crossed below EMA 21 (%.2f)", ema9, ema21));
        } else if (emaBullish) {
            score += 0.30;
            notes.add(String.format(Locale.US, "EMA 9 (%.2f) is above EMA 21 (%.2f)", ema9, ema21));
        } else {
            score -= 0.30;
            notes.add(String.format(Locale.US, "EMA 9 (%.2f) is below EMA 21 (%.2f)", ema9, ema21));
        }

        if (sma20 != null) {
            score += price >= sma20 ? 0.15 : -0.15;
        }
        if (sma50 != null) {
            score += price >= sma50 ? 0.20 : -0.20;
            if (price < sma50) {
                warnings.add(String.format(Locale.US, "Price is trading below SMA 50 (%.2f)", sma50));
            }
        }
        if (sma200 != null) {
            if (price >= sma200) {
                score += 0.25;
                notes.add(String.format(Locale.US, "trading above SMA 200 (%.2f)", sma200));
            } else {
                score -= 0.25;
                warnings.add(String.format(Locale.US, "Price is below long-term SMA 200 (%.2f) - macro headwind", sma200));
            }
        } else {
            warnings.add("Fewer than 200 bars available; SMA 200 omitted");
        }

        if (sma50 != null && sma200 != null) {
            if (sma50 > sma200) {
                score += 0.10;
            } else {
                score -= 0.10;
            }
        }

        double clampedScore = Math.max(-1.0, Math.min(1.0, score));
        SignalDirection emaCrossDir = emaBullish ? SignalDirection.BULLISH : SignalDirection.BEARISH;
        SignalDirection overallDir = clampedScore >= 0.15
                ? SignalDirection.BULLISH
                : (clampedScore <= -0.15 ? SignalDirection.BEARISH : SignalDirection.NEUTRAL);

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("ema9", ema9);
        metrics.put("ema21", ema21);
        metrics.put("emaCrossover", emaCrossDir.name());
        metrics.put("freshCrossover", freshBullishCross || freshBearishCross);
        metrics.put("sma20", sma20);
        metrics.put("sma50", sma50);
        metrics.put("sma200", sma200);

        return new IndicatorSignal(
                NAME,
                overallDir,
                clampedScore,
                0.30,
                String.join("; ", notes),
                metrics,
                warnings
        );
    }
}

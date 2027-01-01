package com.stockanalyzer.strategy;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.ta4j.core.Bar;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.averages.SMAIndicator;
import org.ta4j.core.indicators.helpers.VolumeIndicator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(5)
public class VolumeConfirmationStrategy implements IndicatorStrategy {

    public static final String NAME = "VOLUME_CONFIRMATION";

    private final AppProperties properties;

    public VolumeConfirmationStrategy(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public IndicatorSignal analyze(BarSeries series) {
        int end = series.getEndIndex();
        VolumeIndicator volumeIndicator = new VolumeIndicator(series);
        double currentVolume = volumeIndicator.getValue(end).doubleValue();

        // Compare current bar against the prior 20-period average so a spike does not dilute its own baseline.
        int baselineEnd = end > 0 ? end - 1 : end;
        int lookback = Math.min(20, baselineEnd + 1);
        double avgVolume = new SMAIndicator(volumeIndicator, lookback).getValue(baselineEnd).doubleValue();

        double volumeRatio = avgVolume > 0 ? currentVolume / avgVolume : 1.0;
        double spikeThreshold = properties.risk().volumeSpikeThreshold();
        boolean isSpike = volumeRatio >= spikeThreshold;

        Bar latestBar = series.getBar(end);
        boolean bullishBar = latestBar.getClosePrice().doubleValue() >= latestBar.getOpenPrice().doubleValue();

        double score;
        SignalDirection direction;
        String summary;
        List<String> warnings = new ArrayList<>();

        if (avgVolume <= 0 || currentVolume <= 0) {
            score = 0.0;
            direction = SignalDirection.NEUTRAL;
            summary = "Volume data unavailable or zero for current bar";
            warnings.add("Volume confirmation skipped due to zero reported volume");
        } else if (isSpike) {
            if (bullishBar) {
                score = 0.85;
                direction = SignalDirection.BULLISH;
                summary = String.format(Locale.US, "Volume spike at %.2fx the 20-period average on a bullish candle", volumeRatio);
            } else {
                score = -0.85;
                direction = SignalDirection.BEARISH;
                summary = String.format(Locale.US, "Volume spike at %.2fx the 20-period average on a bearish candle (distribution)", volumeRatio);
                warnings.add(String.format(Locale.US, "Heavy selling volume (%.2fx average) suggests institutional distribution", volumeRatio));
            }
        } else if (volumeRatio >= 1.05) {
            score = bullishBar ? 0.35 : -0.25;
            direction = bullishBar ? SignalDirection.BULLISH : SignalDirection.BEARISH;
            summary = String.format(Locale.US, "Volume is %.2fx average, modestly supporting %s price action",
                    volumeRatio, bullishBar ? "upward" : "downward");
        } else if (volumeRatio >= 0.70) {
            score = 0.0;
            direction = SignalDirection.NEUTRAL;
            summary = String.format(Locale.US, "Volume is %.2fx average (normal participation)", volumeRatio);
        } else {
            score = -0.20;
            direction = SignalDirection.NEUTRAL;
            summary = String.format(Locale.US, "Weak volume at %.2fx the 20-period average - low conviction", volumeRatio);
            warnings.add(String.format(Locale.US, "Sub-average volume (%.2fx) weakens breakout reliability", volumeRatio));
        }

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("volumeRatio", volumeRatio);
        metrics.put("volumeSpike", isSpike);
        metrics.put("currentVolume", currentVolume);
        metrics.put("averageVolume20", avgVolume);

        return new IndicatorSignal(NAME, direction, score, 0.15, summary, metrics, warnings);
    }
}

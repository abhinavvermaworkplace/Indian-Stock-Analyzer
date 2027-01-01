package com.stockanalyzer.service;

import com.stockanalyzer.exception.InsufficientDataException;
import com.stockanalyzer.model.Candle;
import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.strategy.AdxTrendStrengthStrategy;
import com.stockanalyzer.strategy.AtrVolatilityStrategy;
import com.stockanalyzer.strategy.IndicatorStrategy;
import com.stockanalyzer.strategy.MacdTrendStrategy;
import com.stockanalyzer.strategy.MovingAverageStrategy;
import com.stockanalyzer.strategy.RsiMomentumStrategy;
import com.stockanalyzer.strategy.VolumeConfirmationStrategy;
import org.springframework.stereotype.Service;
import org.ta4j.core.BarSeries;
import org.ta4j.core.BaseBarSeriesBuilder;
import org.ta4j.core.num.DecimalNumFactory;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class TechnicalAnalysisEngine {

    private static final int MIN_BARS_REQUIRED = 35;

    private final List<IndicatorStrategy> strategies;

    public TechnicalAnalysisEngine(List<IndicatorStrategy> strategies) {
        this.strategies = strategies;
    }

    public TechnicalSnapshot analyze(MarketDataSnapshot marketData) {
        if (marketData.candles().size() < MIN_BARS_REQUIRED) {
            throw new InsufficientDataException(
                    "Insufficient historical data for " + marketData.symbol()
                            + " (" + marketData.timeframe().getCode() + "): got "
                            + marketData.candles().size() + " bars, need at least " + MIN_BARS_REQUIRED
            );
        }

        BarSeries series = buildBarSeries(marketData);
        List<IndicatorSignal> signals = strategies.stream()
                .map(strategy -> strategy.analyze(series))
                .toList();

        Map<String, IndicatorSignal> byName = signals.stream()
                .collect(Collectors.toMap(IndicatorSignal::name, s -> s));

        Map<String, Object> maMetrics = metricsOf(byName, MovingAverageStrategy.NAME);
        Map<String, Object> rsiMetrics = metricsOf(byName, RsiMomentumStrategy.NAME);
        Map<String, Object> macdMetrics = metricsOf(byName, MacdTrendStrategy.NAME);
        Map<String, Object> atrMetrics = metricsOf(byName, AtrVolatilityStrategy.NAME);
        Map<String, Object> volMetrics = metricsOf(byName, VolumeConfirmationStrategy.NAME);
        Map<String, Object> adxMetrics = metricsOf(byName, AdxTrendStrengthStrategy.NAME);

        return new TechnicalSnapshot(
                marketData.symbol(),
                marketData.timeframe(),
                marketData.candles().get(marketData.candles().size() - 1).close(),
                marketData.candles().size(),
                signals,
                asDouble(rsiMetrics, "rsi14", 50.0),
                asDouble(macdMetrics, "macdLine", 0.0),
                asDouble(macdMetrics, "macdSignalLine", 0.0),
                asDouble(macdMetrics, "macdHistogram", 0.0),
                asDirection(macdMetrics, "macdDirection"),
                asDouble(maMetrics, "ema9", marketData.currentPrice()),
                asDouble(maMetrics, "ema21", marketData.currentPrice()),
                asDirection(maMetrics, "emaCrossover"),
                asNullableDouble(maMetrics, "sma20"),
                asNullableDouble(maMetrics, "sma50"),
                asNullableDouble(maMetrics, "sma200"),
                asDouble(atrMetrics, "atr14", 0.0),
                asDouble(atrMetrics, "atrPercent", 0.0),
                asDouble(volMetrics, "volumeRatio", 1.0),
                Boolean.TRUE.equals(volMetrics.get("volumeSpike")),
                asDouble(adxMetrics, "adx14", 0.0),
                asDouble(adxMetrics, "plusDi14", 0.0),
                asDouble(adxMetrics, "minusDi14", 0.0)
        );
    }

    public BarSeries buildBarSeries(MarketDataSnapshot marketData) {
        BarSeries series = new BaseBarSeriesBuilder()
                .withName(marketData.symbol() + "-" + marketData.timeframe().getCode())
                .withNumFactory(DecimalNumFactory.getInstance())
                .build();

        Duration duration = marketData.timeframe().getBarDuration();
        for (Candle candle : marketData.candles()) {
            series.barBuilder()
                    .timePeriod(duration)
                    .endTime(candle.timestamp())
                    .openPrice(candle.open())
                    .highPrice(candle.high())
                    .lowPrice(candle.low())
                    .closePrice(candle.close())
                    .volume(candle.volume())
                    .add();
        }
        return series;
    }

    private Map<String, Object> metricsOf(Map<String, IndicatorSignal> byName, String name) {
        IndicatorSignal signal = byName.get(name);
        return signal != null ? signal.metrics() : Map.of();
    }

    private double asDouble(Map<String, Object> map, String key, double fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private Double asNullableDouble(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private SignalDirection asDirection(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof String str) {
            return SignalDirection.valueOf(str);
        }
        return SignalDirection.NEUTRAL;
    }
}

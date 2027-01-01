package com.stockanalyzer.intraday.service;

import com.stockanalyzer.exception.InsufficientDataException;
import com.stockanalyzer.model.Candle;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.service.TechnicalAnalysisEngine;
import org.springframework.stereotype.Service;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.ATRIndicator;
import org.ta4j.core.indicators.RSIIndicator;
import org.ta4j.core.indicators.averages.EMAIndicator;
import org.ta4j.core.indicators.averages.SMAIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.indicators.helpers.VolumeIndicator;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Pure intraday indicator engine operating strictly on 5m/15m candles:
 * Session VWAP, 15-minute Opening Range Breakout (09:15-09:30 IST),
 * EMA (9/21), RSI (14), Intraday ATR (14), and 20-bar volume ratio.
 */
@Service
public class IntradayIndicatorService {

    private static final int MIN_INTRADAY_BARS = 30;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalTime ORB_START = LocalTime.of(9, 15);
    private static final LocalTime ORB_END = LocalTime.of(9, 30);

    private final TechnicalAnalysisEngine technicalAnalysisEngine;

    public IntradayIndicatorService(TechnicalAnalysisEngine technicalAnalysisEngine) {
        this.technicalAnalysisEngine = technicalAnalysisEngine;
    }

    public IntradayMetrics compute(MarketDataSnapshot intradayData) {
        List<Candle> candles = intradayData.candles();
        if (candles.size() < MIN_INTRADAY_BARS) {
            throw new InsufficientDataException(
                    "Insufficient intraday candles for " + intradayData.symbol()
                            + " (" + intradayData.timeframe().getCode() + "): got "
                            + candles.size() + ", need at least " + MIN_INTRADAY_BARS
            );
        }

        BarSeries series = technicalAnalysisEngine.buildBarSeries(intradayData);
        int end = series.getEndIndex();
        ClosePriceIndicator close = new ClosePriceIndicator(series);

        double ema9 = new EMAIndicator(close, 9).getValue(end).doubleValue();
        double ema21 = new EMAIndicator(close, 21).getValue(end).doubleValue();
        SignalDirection emaDirection = ema9 > ema21 ? SignalDirection.BULLISH : SignalDirection.BEARISH;

        double rsi14 = new RSIIndicator(close, 14).getValue(end).doubleValue();
        double atr14 = new ATRIndicator(series, 14).getValue(end).doubleValue();

        VolumeIndicator volInd = new VolumeIndicator(series);
        // Yahoo appends a 0-volume closing-tick bar after 15:30 IST; step back to the latest traded bar.
        int volBarIdx = end;
        while (volBarIdx > 0 && volInd.getValue(volBarIdx).doubleValue() <= 0) {
            volBarIdx--;
        }
        double currentVol = volInd.getValue(volBarIdx).doubleValue();
        int baselineEnd = Math.max(0, volBarIdx - 1);
        int lookback = Math.min(20, baselineEnd + 1);
        double avgVol = new SMAIndicator(volInd, lookback).getValue(baselineEnd).doubleValue();
        double volumeRatio = avgVol > 0 ? currentVol / avgVol : 1.0;

        // Isolate the latest trading session date in IST for accurate VWAP and ORB.
        LocalDate latestSessionDate = candles.get(candles.size() - 1).timestamp().atZone(IST).toLocalDate();
        List<Candle> sessionCandles = candles.stream()
                .filter(c -> c.timestamp().atZone(IST).toLocalDate().equals(latestSessionDate))
                .toList();

        double price = intradayData.currentPrice();
        double vwap = computeSessionVwap(sessionCandles, price);
        OrbLevels orb = computeOpeningRange(sessionCandles, price);

        return new IntradayMetrics(
                latestSessionDate,
                price,
                vwap,
                orb.high(),
                orb.low(),
                orb.status(),
                ema9,
                ema21,
                emaDirection,
                rsi14,
                atr14,
                volumeRatio,
                sessionCandles.size()
        );
    }

    double computeSessionVwap(List<Candle> sessionCandles, double fallbackPrice) {
        double cumulativePv = 0.0;
        double cumulativeVol = 0.0;
        for (Candle c : sessionCandles) {
            if (c.volume() <= 0) {
                continue;
            }
            double typicalPrice = (c.high() + c.low() + c.close()) / 3.0;
            cumulativePv += typicalPrice * c.volume();
            cumulativeVol += c.volume();
        }
        return cumulativeVol > 0 ? cumulativePv / cumulativeVol : fallbackPrice;
    }

    OrbLevels computeOpeningRange(List<Candle> sessionCandles, double currentPrice) {
        double high = Double.MIN_VALUE;
        double low = Double.MAX_VALUE;
        int matched = 0;

        for (Candle c : sessionCandles) {
            ZonedDateTime ist = c.timestamp().atZone(IST);
            LocalTime t = ist.toLocalTime();
            // Yahoo bar timestamps represent bar start times; 09:15 covers 09:15-09:30 for 15m,
            // and 09:15, 09:20, 09:25 cover the first 15 minutes for 5m.
            if (!t.isBefore(ORB_START) && t.isBefore(ORB_END)) {
                high = Math.max(high, c.high());
                low = Math.min(low, c.low());
                matched++;
            }
        }

        if (matched == 0) {
            return new OrbLevels(null, null, "UNAVAILABLE");
        }

        String status;
        if (currentPrice > high) {
            status = "BULLISH_BREAKOUT";
        } else if (currentPrice < low) {
            status = "BEARISH_BREAKDOWN";
        } else {
            status = "INSIDE_RANGE";
        }
        return new OrbLevels(high, low, status);
    }

    public record OrbLevels(Double high, Double low, String status) {}

    public record IntradayMetrics(
            LocalDate sessionDate,
            double currentPrice,
            double vwap,
            Double orbHigh,
            Double orbLow,
            String orbStatus,
            double ema9,
            double ema21,
            SignalDirection emaDirection,
            double rsi14,
            double atr14,
            double volumeRatio,
            int sessionBarCount
    ) {}
}

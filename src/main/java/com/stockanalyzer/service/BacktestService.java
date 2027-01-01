package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.BacktestDto;
import com.stockanalyzer.model.MarketDataSnapshot;
import org.springframework.stereotype.Service;
import org.ta4j.core.Bar;
import org.ta4j.core.BarSeries;
import org.ta4j.core.indicators.ATRIndicator;
import org.ta4j.core.indicators.MACDIndicator;
import org.ta4j.core.indicators.RSIIndicator;
import org.ta4j.core.indicators.averages.EMAIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;

/**
 * Lightweight, leak-free 1-year historical simulation using the same
 * trend/momentum/ATR rules as the live decision engine.
 * Entries execute at the next bar's open to avoid look-ahead bias.
 * If both stop-loss and target hit within the same candle, stop-loss is assumed first.
 */
@Service
public class BacktestService {

    private static final int WARMUP_BARS = 35;
    private static final int MAX_HOLDING_BARS = 30;

    private final TechnicalAnalysisEngine technicalAnalysisEngine;
    private final AppProperties properties;

    public BacktestService(TechnicalAnalysisEngine technicalAnalysisEngine, AppProperties properties) {
        this.technicalAnalysisEngine = technicalAnalysisEngine;
        this.properties = properties;
    }

    public BacktestDto runBacktest(MarketDataSnapshot dailyData) {
        int barCount = dailyData.candles().size();
        if (barCount < WARMUP_BARS + 10) {
            return new BacktestDto(0, 0, 0, null, 0.0);
        }

        BarSeries series = technicalAnalysisEngine.buildBarSeries(dailyData);
        ClosePriceIndicator close = new ClosePriceIndicator(series);
        EMAIndicator ema9 = new EMAIndicator(close, 9);
        EMAIndicator ema21 = new EMAIndicator(close, 21);
        MACDIndicator macd = new MACDIndicator(close, 12, 26);
        EMAIndicator macdSignal = new EMAIndicator(macd, 9);
        RSIIndicator rsi = new RSIIndicator(close, 14);
        ATRIndicator atr = new ATRIndicator(series, 14);

        double atrMult = properties.risk().atrStopLossMultiplier();
        double rewardMult = properties.risk().primaryRiskReward();

        int wins = 0;
        int losses = 0;
        double sumReturnPct = 0.0;

        int i = WARMUP_BARS;
        int lastSignalIndex = barCount - 2; // need at least i+1 for entry

        while (i <= lastSignalIndex) {
            double e9 = ema9.getValue(i).doubleValue();
            double e21 = ema21.getValue(i).doubleValue();
            double m = macd.getValue(i).doubleValue();
            double ms = macdSignal.getValue(i).doubleValue();
            double r = rsi.getValue(i).doubleValue();
            double a = atr.getValue(i).doubleValue();

            boolean entrySignal = e9 > e21 && m > ms && r >= 45.0 && r <= 70.0 && a > 0;
            if (!entrySignal) {
                i++;
                continue;
            }

            int entryIdx = i + 1;
            double entryPrice = series.getBar(entryIdx).getOpenPrice().doubleValue();
            if (entryPrice <= 0) {
                i++;
                continue;
            }

            double riskPerShare = atrMult * a;
            double stopLoss = Math.max(0.01, entryPrice - riskPerShare);
            double target = entryPrice + (rewardMult * (entryPrice - stopLoss));

            Double exitPrice = null;
            int maxExitIdx = Math.min(barCount - 1, entryIdx + MAX_HOLDING_BARS);
            int j;

            for (j = entryIdx; j <= maxExitIdx; j++) {
                Bar bar = series.getBar(j);
                double low = bar.getLowPrice().doubleValue();
                double high = bar.getHighPrice().doubleValue();

                if (low <= stopLoss) {
                    exitPrice = stopLoss;
                    break;
                }
                if (high >= target) {
                    exitPrice = target;
                    break;
                }
            }

            if (exitPrice == null) {
                // Only close if we hit max holding period; skip still-open trailing trade.
                if (maxExitIdx == entryIdx + MAX_HOLDING_BARS) {
                    exitPrice = series.getBar(maxExitIdx).getClosePrice().doubleValue();
                    j = maxExitIdx;
                } else {
                    break;
                }
            }

            double returnPct = ((exitPrice - entryPrice) / entryPrice) * 100.0;
            sumReturnPct += returnPct;
            if (returnPct > 0.0) {
                wins++;
            } else {
                losses++;
            }

            i = j + 1;
        }

        int total = wins + losses;
        if (total == 0) {
            return new BacktestDto(0, 0, 0, null, 0.0);
        }

        double winRate = RiskManagementService.round2((wins * 100.0) / total);
        double avgReturn = RiskManagementService.round2(sumReturnPct / total);
        return new BacktestDto(total, wins, losses, winRate, avgReturn);
    }
}

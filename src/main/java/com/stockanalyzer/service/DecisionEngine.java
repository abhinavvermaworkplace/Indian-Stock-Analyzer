package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.DecisionDto;
import com.stockanalyzer.model.IndicatorSignal;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.TradeAction;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class DecisionEngine {

    private final AppProperties properties;

    public DecisionEngine(AppProperties properties) {
        this.properties = properties;
    }

    public DecisionEvaluation evaluate(TechnicalSnapshot daily, TechnicalSnapshot intraday) {
        return evaluate(daily, intraday, SignalDirection.NEUTRAL);
    }

    public DecisionEvaluation evaluate(
            TechnicalSnapshot daily,
            TechnicalSnapshot intraday,
            SignalDirection niftyTrend) {
        double totalWeight = 0.0;
        double weightedScore = 0.0;
        List<String> rationale = new ArrayList<>();

        for (IndicatorSignal signal : daily.signals()) {
            totalWeight += signal.weight();
            weightedScore += signal.score() * signal.weight();
            rationale.add(signal.summary());
        }

        double normalizedScore = totalWeight > 0 ? weightedScore / totalWeight : 0.0;
        double rawConfidence = 50.0 + (normalizedScore * 50.0);

        SignalDirection intradayTrend = SignalDirection.NEUTRAL;
        if (intraday != null) {
            intradayTrend = deriveIntradayTrend(intraday);
            if (intradayTrend == SignalDirection.BULLISH) {
                rawConfidence += 6.0;
                rationale.add(String.format(Locale.US,
                        "Intraday (%s) confirms bullish bias (EMA 9 > EMA 21, RSI %.1f)",
                        intraday.timeframe().getCode(), intraday.rsi14()));
            } else if (intradayTrend == SignalDirection.BEARISH) {
                rawConfidence -= 6.0;
                rationale.add(String.format(Locale.US,
                        "Intraday (%s) shows bearish pressure (EMA 9 < EMA 21, RSI %.1f)",
                        intraday.timeframe().getCode(), intraday.rsi14()));
            } else {
                rationale.add(String.format(Locale.US,
                        "Intraday (%s) structure is mixed/neutral (RSI %.1f)",
                        intraday.timeframe().getCode(), intraday.rsi14()));
            }
        }

        if (niftyTrend == SignalDirection.BULLISH) {
            rawConfidence += 4.0;
            rationale.add("NIFTY 50 broad market trend is bullish");
        } else if (niftyTrend == SignalDirection.BEARISH) {
            rawConfidence -= 8.0;
            rationale.add("NIFTY 50 broad market trend is bearish - headwind for longs");
        }

        int confidence = (int) Math.round(Math.max(0.0, Math.min(100.0, rawConfidence)));
        TradeAction action = mapScoreToAction(confidence);

        // Safety guardrails to avoid chasing overextended or structurally broken setups
        double extremeRsi = properties.risk().rsiExtremeOverbought();
        if (daily.rsi14() >= extremeRsi && action == TradeAction.STRONG_BUY) {
            action = TradeAction.BUY;
            rationale.add(String.format(Locale.US,
                    "Downgraded from STRONG_BUY due to extreme RSI (%.1f >= %.0f)", daily.rsi14(), extremeRsi));
        }

        boolean belowSma200 = daily.sma200() != null && daily.latestClose() < daily.sma200();
        if (belowSma200 && daily.emaCrossoverDirection() == SignalDirection.BEARISH && action == TradeAction.STRONG_BUY) {
            action = TradeAction.BUY;
            rationale.add("Downgraded from STRONG_BUY while price remains below SMA 200 with bearish EMA alignment");
        }

        if (daily.atrPercent() >= properties.risk().highVolatilityAtrPct() && action == TradeAction.STRONG_BUY) {
            action = TradeAction.BUY;
            rationale.add(String.format(Locale.US,
                    "Downgraded from STRONG_BUY due to elevated ATR volatility (%.2f%%)", daily.atrPercent()));
        }

        if (daily.adx14() > 0 && daily.adx14() < 20.0 && action == TradeAction.STRONG_BUY) {
            action = TradeAction.BUY;
            rationale.add(String.format(Locale.US,
                    "Downgraded from STRONG_BUY due to weak/sideways trend (ADX %.1f < 20)", daily.adx14()));
        }

        if (niftyTrend == SignalDirection.BEARISH && action == TradeAction.STRONG_BUY) {
            action = TradeAction.BUY;
            rationale.add("Downgraded from STRONG_BUY while NIFTY 50 trend is bearish");
        }

        return new DecisionEvaluation(new DecisionDto(action, confidence, rationale), intradayTrend);
    }

    private SignalDirection deriveIntradayTrend(TechnicalSnapshot intraday) {
        int votes = 0;
        if (intraday.emaCrossoverDirection() == SignalDirection.BULLISH) {
            votes++;
        } else if (intraday.emaCrossoverDirection() == SignalDirection.BEARISH) {
            votes--;
        }
        if (intraday.macdDirection() == SignalDirection.BULLISH) {
            votes++;
        } else if (intraday.macdDirection() == SignalDirection.BEARISH) {
            votes--;
        }
        if (intraday.rsi14() >= 52.0 && intraday.rsi14() <= properties.risk().rsiOverbought()) {
            votes++;
        } else if (intraday.rsi14() <= 48.0) {
            votes--;
        }

        if (votes >= 2) {
            return SignalDirection.BULLISH;
        }
        if (votes <= -2) {
            return SignalDirection.BEARISH;
        }
        return SignalDirection.NEUTRAL;
    }

    private TradeAction mapScoreToAction(int confidence) {
        if (confidence >= 75) {
            return TradeAction.STRONG_BUY;
        }
        if (confidence >= 60) {
            return TradeAction.BUY;
        }
        if (confidence >= 45) {
            return TradeAction.HOLD;
        }
        if (confidence >= 30) {
            return TradeAction.WAIT;
        }
        return TradeAction.AVOID;
    }

    public record DecisionEvaluation(DecisionDto decision, SignalDirection intradayTrend) {}
}

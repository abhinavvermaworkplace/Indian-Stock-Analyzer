package com.stockanalyzer.intraday.service;

import com.stockanalyzer.client.MarketDataClient;
import com.stockanalyzer.client.StockNewsClient;
import com.stockanalyzer.exception.InvalidTickerException;
import com.stockanalyzer.intraday.dto.IntradayAction;
import com.stockanalyzer.intraday.dto.IntradayAnalysisRequest;
import com.stockanalyzer.intraday.dto.IntradayAnalysisResponse;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.service.MarketHoursService;
import com.stockanalyzer.service.RiskManagementService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dedicated Intraday (MIS, same-day) analysis flow.
 * Completely independent from Swing/Delivery (CNC) logic.
 */
@Service
public class IntradayAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(IntradayAnalysisService.class);
    private static final String NIFTY_SYMBOL = "^NSEI";
    private static final int MAX_NEWS_ITEMS = 3;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static final double INTRADAY_ATR_SL_MULT = 1.5;
    private static final double INTRADAY_RR_TARGET_1 = 1.5;
    private static final double INTRADAY_RR_TARGET_2 = 2.5;

    private final MarketDataClient marketDataClient;
    private final IntradayIndicatorService intradayIndicatorService;
    private final MarketHoursService marketHoursService;
    private final StockNewsClient stockNewsClient;

    public IntradayAnalysisService(
            MarketDataClient marketDataClient,
            IntradayIndicatorService intradayIndicatorService,
            MarketHoursService marketHoursService,
            StockNewsClient stockNewsClient) {
        this.marketDataClient = marketDataClient;
        this.intradayIndicatorService = intradayIndicatorService;
        this.marketHoursService = marketHoursService;
        this.stockNewsClient = stockNewsClient;
    }

    public IntradayAnalysisResponse analyze(IntradayAnalysisRequest request) {
        String symbol = normalizeSymbol(request.symbol());
        double maxRiskAmount = resolveMaxRiskAmount(request);
        Timeframe interval = Timeframe.fromIntradayCode(request.interval(), Timeframe.M15);
        return analyzeInternal(symbol, request.capital(), maxRiskAmount, interval, null, true);
    }

    IntradayAnalysisResponse analyzeForScreener(
            String symbol,
            double capital,
            double maxRiskAmount,
            Timeframe interval,
            SignalDirection precomputedNiftyTrend) {
        return analyzeInternal(symbol, capital, maxRiskAmount, interval, precomputedNiftyTrend, false);
    }

    private IntradayAnalysisResponse analyzeInternal(
            String symbol,
            double capital,
            double maxRiskAmount,
            Timeframe interval,
            SignalDirection precomputedNiftyTrend,
            boolean includeNews) {

        MarketDataSnapshot intradayData = marketDataClient.fetchIntradayHistory(symbol, interval);
        IntradayIndicatorService.IntradayMetrics m = intradayIndicatorService.compute(intradayData);
        SignalDirection niftyTrend = precomputedNiftyTrend != null
                ? precomputedNiftyTrend
                : fetchNiftyIntradayTrendSafely(symbol, interval, m);

        String marketStatus = marketHoursService.getMarketStatus();
        String sessionPhase = resolveSessionPhase(Instant.now());

        EvaluationResult eval = evaluateSetup(m, niftyTrend, sessionPhase);

        double entry = RiskManagementService.round2(m.currentPrice());
        double atr = m.atr14() > 0 ? m.atr14() : m.currentPrice() * 0.005;
        double riskPerShare = Math.max(0.05, RiskManagementService.round2(INTRADAY_ATR_SL_MULT * atr));

        boolean isShort = eval.action() == IntradayAction.SELL_SHORT;
        boolean isActionable = eval.action() == IntradayAction.BUY_LONG || isShort;

        double stopLoss;
        double target1;
        double target2;
        if (isShort) {
            stopLoss = RiskManagementService.round2(entry + riskPerShare);
            target1 = RiskManagementService.round2(Math.max(0.05, entry - (INTRADAY_RR_TARGET_1 * riskPerShare)));
            target2 = RiskManagementService.round2(Math.max(0.05, entry - (INTRADAY_RR_TARGET_2 * riskPerShare)));
        } else {
            stopLoss = RiskManagementService.round2(Math.max(0.05, entry - riskPerShare));
            target1 = RiskManagementService.round2(entry + (INTRADAY_RR_TARGET_1 * riskPerShare));
            target2 = RiskManagementService.round2(entry + (INTRADAY_RR_TARGET_2 * riskPerShare));
        }

        int riskBasedQty = (int) Math.floor(maxRiskAmount / riskPerShare);
        int capitalCappedQty = (int) Math.floor(capital / entry);
        int quantity = isActionable ? Math.max(0, Math.min(riskBasedQty, capitalCappedQty)) : 0;

        // Approximate MIS round-trip charges (discount broker cap Rs 20/order + STT 0.025% sell + txn/GST/stamp)
        double estimatedCharges = estimateIntradayCharges(entry, quantity);
        if (isActionable && quantity > 0) {
            double potentialGrossProfitT1 = Math.abs(target1 - entry) * quantity;
            if (estimatedCharges > potentialGrossProfitT1 * 0.35) {
                eval.why().add(String.format(Locale.US,
                        "High charges warning: ~INR %.2f eats >35%% of Target 1 profit", estimatedCharges));
            }
        }

        String squareOffNote = "Square off MIS position manually or via SL+Target OCO before 15:15 IST (broker auto-square-off risk).";
        List<String> recentNews = (includeNews && stockNewsClient != null)
                ? stockNewsClient.fetchRecentHeadlines(symbol, MAX_NEWS_ITEMS)
                : List.of();

        return new IntradayAnalysisResponse(
                symbol,
                interval.getCode(),
                marketStatus,
                sessionPhase,
                niftyTrend.name(),
                eval.action(),
                eval.confidence(),
                entry,
                RiskManagementService.round2(m.vwap()),
                m.orbStatus(),
                roundNullable(m.orbHigh()),
                roundNullable(m.orbLow()),
                RiskManagementService.round2(m.rsi14()),
                RiskManagementService.round2(atr),
                RiskManagementService.round2(m.volumeRatio()),
                isActionable ? entry : null,
                stopLoss,
                target1,
                target2,
                quantity,
                maxRiskAmount,
                estimatedCharges,
                squareOffNote,
                eval.why(),
                recentNews
        );
    }

    EvaluationResult evaluateSetup(
            IntradayIndicatorService.IntradayMetrics m,
            SignalDirection niftyTrend,
            String sessionPhase) {
        double score = 50.0;
        List<String> why = new ArrayList<>();

        // 1. Session VWAP (core institutional intraday anchor)
        if (m.currentPrice() > m.vwap()) {
            score += 14.0;
            why.add(String.format(Locale.US, "Above VWAP (%.2f)", m.vwap()));
        } else if (m.currentPrice() < m.vwap()) {
            score -= 14.0;
            why.add(String.format(Locale.US, "Below VWAP (%.2f)", m.vwap()));
        }

        // 2. 15-minute Opening Range Breakout (09:15-09:30 IST)
        if ("BULLISH_BREAKOUT".equals(m.orbStatus())) {
            score += 12.0;
            why.add(String.format(Locale.US, "ORB breakout above %.2f", m.orbHigh()));
        } else if ("BEARISH_BREAKDOWN".equals(m.orbStatus())) {
            score -= 12.0;
            why.add(String.format(Locale.US, "ORB breakdown below %.2f", m.orbLow()));
        } else if ("INSIDE_RANGE".equals(m.orbStatus())) {
            why.add("Inside 15m Opening Range - breakout pending");
        }

        // 3. Intraday EMA 9 / 21 trend
        if (m.emaDirection() == SignalDirection.BULLISH) {
            score += 10.0;
            why.add("EMA 9 > EMA 21 (bullish)");
        } else {
            score -= 10.0;
            why.add("EMA 9 < EMA 21 (bearish)");
        }

        // 4. Intraday RSI (14) momentum & exhaustion guard
        if (m.rsi14() > 75.0) {
            score -= 6.0;
            why.add(String.format(Locale.US, "RSI %.1f overextended (>75) - pullback risk", m.rsi14()));
        } else if (m.rsi14() < 25.0) {
            score += 6.0;
            why.add(String.format(Locale.US, "RSI %.1f deeply oversold (<25) - bounce risk", m.rsi14()));
        } else if (m.rsi14() >= 55.0) {
            score += 8.0;
            why.add(String.format(Locale.US, "RSI %.1f bullish momentum", m.rsi14()));
        } else if (m.rsi14() <= 45.0) {
            score -= 8.0;
            why.add(String.format(Locale.US, "RSI %.1f bearish momentum", m.rsi14()));
        }

        // 5. Intraday Volume confirmation
        if (m.volumeRatio() >= 1.5) {
            double volBoost = score >= 50.0 ? 7.0 : -7.0;
            score += volBoost;
            why.add(String.format(Locale.US, "Volume spike (%.1fx avg)", m.volumeRatio()));
        } else if (m.volumeRatio() < 0.6) {
            why.add(String.format(Locale.US, "Low volume (%.1fx avg) - weak conviction", m.volumeRatio()));
        }

        // 6. NIFTY 50 intraday broad-market alignment
        if (niftyTrend == SignalDirection.BULLISH) {
            score += 6.0;
            why.add("NIFTY 50 intraday bullish");
        } else if (niftyTrend == SignalDirection.BEARISH) {
            score -= 6.0;
            why.add("NIFTY 50 intraday bearish");
        }

        int confidence = (int) Math.round(Math.max(0.0, Math.min(100.0, score)));
        IntradayAction action;
        if (confidence >= 68) {
            action = IntradayAction.BUY_LONG;
        } else if (confidence <= 32) {
            action = IntradayAction.SELL_SHORT;
        } else {
            action = IntradayAction.WAIT;
        }

        // Do not rush into trades while price is still trapped inside the 15-min Opening Range.
        if ("INSIDE_RANGE".equals(m.orbStatus()) && action != IntradayAction.WAIT) {
            action = IntradayAction.WAIT;
            why.add("Waiting for clean breakout outside 15m Opening Range before entry");
        }

        // Convert raw directional score into conviction strength for shorts (e.g., 20 -> 80% bearish confidence)
        int displayConfidence = (action == IntradayAction.SELL_SHORT || confidence <= 32)
                ? (100 - confidence)
                : confidence;

        // Flag counter-trend setups opposing NIFTY 50 intraday direction
        if (action == IntradayAction.BUY_LONG && niftyTrend == SignalDirection.BEARISH) {
            displayConfidence = Math.min(displayConfidence, 69);
            why.add("Caution: counter-trend long against bearish NIFTY 50");
        } else if (action == IntradayAction.SELL_SHORT && niftyTrend == SignalDirection.BULLISH) {
            displayConfidence = Math.min(displayConfidence, 69);
            why.add("Caution: counter-trend short against bullish NIFTY 50");
        }

        // Strict session-timing safety guards for intraday
        if ("OPENING_VOLATILITY".equals(sessionPhase)) {
            action = IntradayAction.WAIT;
            why.add("Opening volatility (09:15-09:30 IST) - wait for ORB close");
        } else if ("LATE_SESSION".equals(sessionPhase)) {
            action = IntradayAction.AVOID;
            why.add("Late session (>14:30 IST) - avoid fresh intraday entries");
        } else if ("CLOSED".equals(sessionPhase)) {
            why.add("Market closed - levels from last session");
        }

        return new EvaluationResult(action, displayConfidence, why);
    }

    String resolveSessionPhase(Instant instant) {
        ZonedDateTime ist = instant.atZone(IST);
        DayOfWeek day = ist.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            return "CLOSED";
        }
        LocalTime t = ist.toLocalTime();
        if (t.isBefore(LocalTime.of(9, 15)) || t.isAfter(LocalTime.of(15, 30))) {
            return "CLOSED";
        }
        if (t.isBefore(LocalTime.of(9, 30))) {
            return "OPENING_VOLATILITY";
        }
        if (t.isBefore(LocalTime.of(14, 30))) {
            return "PRIME_SESSION";
        }
        return "LATE_SESSION";
    }

    double estimateIntradayCharges(double price, int quantity) {
        if (quantity <= 0 || price <= 0) {
            return 0.0;
        }
        double sideTurnover = price * quantity;
        double roundTripTurnover = sideTurnover * 2.0;
        double brokeragePerSide = Math.min(20.0, sideTurnover * 0.0003);
        double totalBrokerage = brokeragePerSide * 2.0;
        double stt = sideTurnover * 0.00025; // sell side only
        double exchangeTxn = roundTripTurnover * 0.0000325;
        double sebi = roundTripTurnover * 0.000001;
        double stampDuty = sideTurnover * 0.00003; // buy side only
        double gst = (totalBrokerage + exchangeTxn + sebi) * 0.18;
        return RiskManagementService.round2(totalBrokerage + stt + exchangeTxn + sebi + stampDuty + gst);
    }

    double resolveMaxRiskAmount(IntradayAnalysisRequest request) {
        boolean hasAmount = request.riskAmount() != null;
        boolean hasPercentage = request.riskPercentage() != null;
        if (!hasAmount && !hasPercentage) {
            throw new IllegalArgumentException(
                    "Provide either 'riskAmount' (e.g., 200) or 'riskPercentage' (e.g., 1.0)."
            );
        }
        if (hasAmount && hasPercentage) {
            throw new IllegalArgumentException("Provide either 'riskAmount' or 'riskPercentage', not both.");
        }
        if (hasAmount) {
            if (request.riskAmount() > request.capital()) {
                throw new IllegalArgumentException(
                        String.format(Locale.US, "riskAmount (%.2f) cannot exceed capital (%.2f).",
                                request.riskAmount(), request.capital())
                );
            }
            return RiskManagementService.round2(request.riskAmount());
        }
        return RiskManagementService.round2(request.capital() * (request.riskPercentage() / 100.0));
    }

    SignalDirection fetchNiftyIntradayTrendSafely(
            String symbol,
            Timeframe interval,
            IntradayIndicatorService.IntradayMetrics stockMetrics) {
        try {
            IntradayIndicatorService.IntradayMetrics nifty = NIFTY_SYMBOL.equals(symbol)
                    ? stockMetrics
                    : intradayIndicatorService.compute(marketDataClient.fetchIntradayHistory(NIFTY_SYMBOL, interval));

            int votes = 0;
            votes += nifty.currentPrice() >= nifty.vwap() ? 1 : -1;
            votes += nifty.emaDirection() == SignalDirection.BULLISH ? 1 : -1;
            if (votes >= 2) {
                return SignalDirection.BULLISH;
            }
            if (votes <= -2) {
                return SignalDirection.BEARISH;
            }
            return SignalDirection.NEUTRAL;
        } catch (Exception ex) {
            log.warn("NIFTY 50 intraday check unavailable: {}", ex.getMessage());
            return SignalDirection.NEUTRAL;
        }
    }

    private String normalizeSymbol(String rawSymbol) {
        String s = rawSymbol.trim().toUpperCase(Locale.ROOT);
        if (!s.startsWith("^") && !s.endsWith(".NS") && !s.endsWith(".BO")) {
            throw new InvalidTickerException(
                    "Invalid Indian stock ticker '" + rawSymbol
                            + "'. Append '.NS' for NSE (e.g., SBIN.NS) or '.BO' for BSE (e.g., TCS.BO)."
            );
        }
        return s;
    }

    private Double roundNullable(Double value) {
        return value != null ? RiskManagementService.round2(value) : null;
    }

    record EvaluationResult(IntradayAction action, int confidence, List<String> why) {}
}

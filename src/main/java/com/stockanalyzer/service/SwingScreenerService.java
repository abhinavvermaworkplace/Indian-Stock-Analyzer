package com.stockanalyzer.service;

import com.stockanalyzer.client.MarketDataClient;
import com.stockanalyzer.client.StockNewsClient;
import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.BacktestDto;
import com.stockanalyzer.dto.SwingPickItemDto;
import com.stockanalyzer.dto.SwingPickRequest;
import com.stockanalyzer.dto.SwingPicksResponse;
import com.stockanalyzer.exception.RateLimitExceededException;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.TradeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Scans a curated liquid NSE blue-chip universe (or user-provided watchlist)
 * using daily candles only (swing horizon: 3-15 trading days) and surfaces
 * at most the top 1-5 highest-quality setups that fit the user's capital and risk.
 */
@Service
public class SwingScreenerService {

    private static final Logger log = LoggerFactory.getLogger(SwingScreenerService.class);
    private static final String NIFTY_SYMBOL = "^NSEI";
    private static final int DEFAULT_LIMIT = 2;
    private static final int MAX_NEWS_ITEMS = 3;
    private static final int MIN_CONFIDENCE = 60;
    private static final double MAX_SWING_ATR_PCT = 4.5;

    static final List<String> DEFAULT_UNIVERSE = List.of(
            "RELIANCE.NS", "TCS.NS", "HDFCBANK.NS", "ICICIBANK.NS", "INFY.NS",
            "SBIN.NS", "BHARTIARTL.NS", "ITC.NS", "LT.NS", "KOTAKBANK.NS",
            "AXISBANK.NS", "HINDUNILVR.NS", "MARUTI.NS", "SUNPHARMA.NS", "TITAN.NS",
            "BAJFINANCE.NS", "HCLTECH.NS", "WIPRO.NS", "NTPC.NS", "POWERGRID.NS",
            "ULTRACEMCO.NS", "M&M.NS", "ASIANPAINT.NS", "TATASTEEL.NS", "ADANIPORTS.NS"
    );

    private final MarketDataClient marketDataClient;
    private final StockNewsClient stockNewsClient;
    private final TechnicalAnalysisEngine technicalAnalysisEngine;
    private final DecisionEngine decisionEngine;
    private final RiskManagementService riskManagementService;
    private final BacktestService backtestService;
    private final MarketHoursService marketHoursService;
    private final AppProperties properties;

    public SwingScreenerService(
            MarketDataClient marketDataClient,
            StockNewsClient stockNewsClient,
            TechnicalAnalysisEngine technicalAnalysisEngine,
            DecisionEngine decisionEngine,
            RiskManagementService riskManagementService,
            BacktestService backtestService,
            MarketHoursService marketHoursService,
            AppProperties properties) {
        this.marketDataClient = marketDataClient;
        this.stockNewsClient = stockNewsClient;
        this.technicalAnalysisEngine = technicalAnalysisEngine;
        this.decisionEngine = decisionEngine;
        this.riskManagementService = riskManagementService;
        this.backtestService = backtestService;
        this.marketHoursService = marketHoursService;
        this.properties = properties;
    }

    public SwingPicksResponse findTopPicks(SwingPickRequest request) {
        double maxRiskAmount = resolveMaxRiskAmount(request);
        int limit = request.limit() != null ? request.limit() : DEFAULT_LIMIT;
        List<String> universe = resolveUniverse(request.symbols());

        String marketStatus = marketHoursService.getMarketStatus();
        SignalDirection niftyTrend = fetchNiftyTrendSafely();

        List<Candidate> candidates = new ArrayList<>();
        int scanned = 0;

        for (String symbol : universe) {
            try {
                MarketDataSnapshot dailyData = marketDataClient.fetchDailyHistory(symbol);
                TechnicalSnapshot dailySnapshot = technicalAnalysisEngine.analyze(dailyData);
                scanned++;

                DecisionEngine.DecisionEvaluation eval = decisionEngine.evaluate(dailySnapshot, null, niftyTrend);
                TradeAction action = eval.decision().status();
                int confidence = eval.decision().confidenceScore();

                boolean isBuy = action == TradeAction.BUY || action == TradeAction.STRONG_BUY;
                if (!isBuy || confidence < MIN_CONFIDENCE || dailySnapshot.atrPercent() > MAX_SWING_ATR_PCT) {
                    continue;
                }

                RiskManagementService.RiskCalculationResult riskResult = riskManagementService.calculate(
                        dailyData.currentPrice(),
                        request.capital(),
                        maxRiskAmount,
                        dailySnapshot,
                        action
                );

                if (riskResult.tradePlan().recommendedQuantity() < 1) {
                    continue;
                }

                BacktestDto backtest = backtestService.runBacktest(dailyData);
                double rankScore = computeRankScore(confidence, dailySnapshot.adx14(), backtest);

                candidates.add(new Candidate(
                        symbol, action, confidence, RiskManagementService.round2(rankScore),
                        dailySnapshot, backtest, riskResult.tradePlan(), dailyData.currentPrice()
                ));
            } catch (RateLimitExceededException ex) {
                log.warn("Yahoo Finance rate limit hit while scanning {}; returning best results so far.", symbol);
                break;
            } catch (Exception ex) {
                log.warn("Skipping {} during swing scan: {}", symbol, ex.getMessage());
            }
        }

        candidates.sort(Comparator.comparingDouble(Candidate::rankScore).reversed());

        List<SwingPickItemDto> picks = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, candidates.size()); i++) {
            Candidate c = candidates.get(i);
            picks.add(toDto(i + 1, c, niftyTrend));
        }

        String message = buildSummaryMessage(picks.size(), candidates.size(), scanned, niftyTrend);
        String note = "Swing screener (3-15 day CNC delivery) only - verify news, earnings dates, and exchange flags before placing GTT SL+Target orders.";

        return new SwingPicksResponse(
                marketStatus,
                niftyTrend.name(),
                scanned,
                candidates.size(),
                message,
                picks,
                note
        );
    }

    double computeRankScore(int confidence, double adx14, BacktestDto backtest) {
        double score = confidence;
        if (backtest != null && backtest.totalTrades() >= 3 && backtest.winRatePercent() != null) {
            score += (backtest.winRatePercent() - 50.0) * 0.35;
        }
        if (adx14 >= 25.0) {
            score += 5.0;
        } else if (adx14 > 0 && adx14 < 20.0) {
            score -= 8.0;
        }
        return score;
    }

    double resolveMaxRiskAmount(SwingPickRequest request) {
        boolean hasAmount = request.riskAmount() != null;
        boolean hasPercentage = request.riskPercentage() != null;

        if (!hasAmount && !hasPercentage) {
            throw new IllegalArgumentException(
                    "Provide either 'riskAmount' (e.g., 500) or 'riskPercentage' (e.g., 2.0) in the request body."
            );
        }
        if (hasAmount && hasPercentage) {
            throw new IllegalArgumentException(
                    "Provide either 'riskAmount' or 'riskPercentage', not both."
            );
        }
        if (hasAmount) {
            if (request.riskAmount() > request.capital()) {
                throw new IllegalArgumentException(
                        String.format(Locale.US,
                                "riskAmount (%.2f) cannot exceed capital (%.2f).",
                                request.riskAmount(), request.capital())
                );
            }
            return RiskManagementService.round2(request.riskAmount());
        }
        return RiskManagementService.round2(request.capital() * (request.riskPercentage() / 100.0));
    }

    private List<String> resolveUniverse(List<String> customSymbols) {
        if (customSymbols == null || customSymbols.isEmpty()) {
            return DEFAULT_UNIVERSE;
        }
        List<String> normalized = new ArrayList<>();
        for (String raw : customSymbols) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String s = raw.trim().toUpperCase(Locale.ROOT);
            if (!s.startsWith("^") && !s.endsWith(".NS") && !s.endsWith(".BO")) {
                s = s + ".NS";
            }
            normalized.add(s);
        }
        return normalized.isEmpty() ? DEFAULT_UNIVERSE : normalized;
    }

    private SignalDirection fetchNiftyTrendSafely() {
        try {
            TechnicalSnapshot nifty = technicalAnalysisEngine.analyze(
                    marketDataClient.fetchDailyHistory(NIFTY_SYMBOL));
            int votes = 0;
            if (nifty.emaCrossoverDirection() == SignalDirection.BULLISH) {
                votes++;
            } else if (nifty.emaCrossoverDirection() == SignalDirection.BEARISH) {
                votes--;
            }
            if (nifty.sma50() != null) {
                votes += nifty.latestClose() >= nifty.sma50() ? 1 : -1;
            }
            if (votes >= 2) {
                return SignalDirection.BULLISH;
            }
            if (votes <= -2) {
                return SignalDirection.BEARISH;
            }
            return SignalDirection.NEUTRAL;
        } catch (Exception ex) {
            log.warn("NIFTY 50 trend check unavailable during swing scan: {}", ex.getMessage());
            return SignalDirection.NEUTRAL;
        }
    }

    private SwingPickItemDto toDto(int rank, Candidate c, SignalDirection niftyTrend) {
        TechnicalSnapshot ind = c.snapshot();
        List<String> why = new ArrayList<>();

        List<String> aboveSmas = new ArrayList<>();
        if (ind.sma20() != null && c.currentPrice() >= ind.sma20()) {
            aboveSmas.add("20");
        }
        if (ind.sma50() != null && c.currentPrice() >= ind.sma50()) {
            aboveSmas.add("50");
        }
        if (ind.sma200() != null && c.currentPrice() >= ind.sma200()) {
            aboveSmas.add("200");
        }
        if (!aboveSmas.isEmpty()) {
            why.add("Above SMA " + String.join("/", aboveSmas));
        }

        why.add("MACD " + ind.macdDirection().name().toLowerCase(Locale.ROOT)
                + String.format(Locale.US, ", RSI %.1f", ind.rsi14()));

        if (ind.adx14() >= 25.0) {
            why.add(String.format(Locale.US, "Strong trend (ADX %.1f)", ind.adx14()));
        } else if (ind.adx14() > 0 && ind.adx14() < 20.0) {
            why.add(String.format(Locale.US, "Weak trend (ADX %.1f) - watch closely", ind.adx14()));
        }

        if (ind.volumeRatio() >= properties.risk().volumeSpikeThreshold()) {
            why.add(String.format(Locale.US, "Volume spike (%.1fx avg)", ind.volumeRatio()));
        }
        if (niftyTrend == SignalDirection.BULLISH) {
            why.add("NIFTY 50 trend bullish");
        } else if (niftyTrend == SignalDirection.BEARISH) {
            why.add("Caution: NIFTY 50 trend bearish");
        }

        String winRate = (c.backtest() == null || c.backtest().totalTrades() == 0 || c.backtest().winRatePercent() == null)
                ? "N/A (0 trades)"
                : String.format(Locale.US, "%.1f%% (%d/%d)",
                c.backtest().winRatePercent(), c.backtest().wins(), c.backtest().totalTrades());

        List<String> recentNews = stockNewsClient != null
                ? stockNewsClient.fetchRecentHeadlines(c.symbol(), MAX_NEWS_ITEMS)
                : List.of();

        return new SwingPickItemDto(
                rank,
                c.symbol(),
                c.action(),
                c.confidence(),
                c.rankScore(),
                RiskManagementService.round2(ind.adx14()),
                winRate,
                RiskManagementService.round2(c.currentPrice()),
                c.tradePlan().entryPrice(),
                c.tradePlan().stopLoss(),
                c.tradePlan().target1(),
                c.tradePlan().target2(),
                c.tradePlan().recommendedQuantity(),
                c.tradePlan().capitalRequired(),
                c.tradePlan().maxRiskAmount(),
                why,
                recentNews
        );
    }

    private String buildSummaryMessage(int returned, int qualified, int scanned, SignalDirection niftyTrend) {
        if (returned == 0) {
            if (niftyTrend == SignalDirection.BEARISH) {
                return String.format(Locale.US,
                        "No qualified swing setups out of %d stocks (NIFTY 50 is bearish) - staying in cash is safer.",
                        scanned);
            }
            return String.format(Locale.US,
                    "No stocks out of %d met BUY + risk/capital criteria today - stay in cash or raise capital/riskAmount.",
                    scanned);
        }
        return String.format(Locale.US,
                "Top %d swing pick(s) from %d qualified out of %d liquid NSE stocks.",
                returned, qualified, scanned);
    }

    private record Candidate(
            String symbol,
            TradeAction action,
            int confidence,
            double rankScore,
            TechnicalSnapshot snapshot,
            BacktestDto backtest,
            com.stockanalyzer.dto.TradePlanDto tradePlan,
            double currentPrice
    ) {}
}

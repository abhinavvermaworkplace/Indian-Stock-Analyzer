package com.stockanalyzer.intraday.service;

import com.stockanalyzer.client.StockNewsClient;
import com.stockanalyzer.exception.RateLimitExceededException;
import com.stockanalyzer.intraday.dto.IntradayAction;
import com.stockanalyzer.intraday.dto.IntradayAnalysisResponse;
import com.stockanalyzer.intraday.dto.IntradayPickItemDto;
import com.stockanalyzer.intraday.dto.IntradayPickRequest;
import com.stockanalyzer.intraday.dto.IntradayPicksResponse;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.service.MarketHoursService;
import com.stockanalyzer.service.RiskManagementService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Dedicated Intraday (MIS) screener scanning 25 high-liquidity NSE F&O/NIFTY 50 stocks.
 * Returns only the top 1-5 clean ORB breakout/breakdown setups aligned with risk & charge limits.
 * Completely independent from Swing/Delivery screener.
 */
@Service
public class IntradayScreenerService {

    private static final Logger log = LoggerFactory.getLogger(IntradayScreenerService.class);
    private static final int DEFAULT_LIMIT = 2;
    private static final int MIN_CONFIDENCE = 68;
    private static final int MAX_NEWS_ITEMS = 3;
    private static final double MAX_CHARGES_TO_T1_RATIO = 0.40;

    static final List<String> DEFAULT_UNIVERSE = List.of(
            "RELIANCE.NS", "TCS.NS", "HDFCBANK.NS", "ICICIBANK.NS", "INFY.NS",
            "SBIN.NS", "BHARTIARTL.NS", "ITC.NS", "LT.NS", "KOTAKBANK.NS",
            "AXISBANK.NS", "HINDUNILVR.NS", "MARUTI.NS", "SUNPHARMA.NS", "TITAN.NS",
            "BAJFINANCE.NS", "HCLTECH.NS", "WIPRO.NS", "NTPC.NS", "POWERGRID.NS",
            "ULTRACEMCO.NS", "M&M.NS", "ASIANPAINT.NS", "TATASTEEL.NS", "ADANIPORTS.NS"
    );

    private final IntradayAnalysisService intradayAnalysisService;
    private final MarketHoursService marketHoursService;
    private final StockNewsClient stockNewsClient;

    public IntradayScreenerService(
            IntradayAnalysisService intradayAnalysisService,
            MarketHoursService marketHoursService,
            StockNewsClient stockNewsClient) {
        this.intradayAnalysisService = intradayAnalysisService;
        this.marketHoursService = marketHoursService;
        this.stockNewsClient = stockNewsClient;
    }

    public IntradayPicksResponse findTopPicks(IntradayPickRequest request) {
        double maxRiskAmount = resolveMaxRiskAmount(request);
        int limit = request.limit() != null ? request.limit() : DEFAULT_LIMIT;
        Timeframe interval = Timeframe.fromIntradayCode(request.interval(), Timeframe.M15);
        List<String> universe = resolveUniverse(request.symbols());

        String marketStatus = marketHoursService.getMarketStatus();
        String sessionPhase = intradayAnalysisService.resolveSessionPhase(Instant.now());
        SignalDirection niftyTrend = intradayAnalysisService.fetchNiftyIntradayTrendSafely("", interval, null);

        List<Candidate> candidates = new ArrayList<>();
        int scanned = 0;

        for (String symbol : universe) {
            try {
                IntradayAnalysisResponse resp = intradayAnalysisService.analyzeForScreener(
                        symbol, request.capital(), maxRiskAmount, interval, niftyTrend);
                scanned++;

                if (!qualifies(resp)) {
                    continue;
                }

                double rankScore = computeRankScore(resp, niftyTrend);
                candidates.add(new Candidate(resp, RiskManagementService.round2(rankScore)));
            } catch (RateLimitExceededException ex) {
                log.warn("Yahoo Finance rate limit hit while scanning intraday {}; returning best results so far.", symbol);
                break;
            } catch (Exception ex) {
                log.warn("Skipping {} during intraday scan: {}", symbol, ex.getMessage());
            }
        }

        candidates.sort(Comparator.comparingDouble(Candidate::rankScore).reversed());

        List<IntradayPickItemDto> picks = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, candidates.size()); i++) {
            Candidate c = candidates.get(i);
            IntradayAnalysisResponse r = c.response();
            List<String> news = stockNewsClient != null
                    ? stockNewsClient.fetchRecentHeadlines(r.symbol(), MAX_NEWS_ITEMS)
                    : List.of();

            picks.add(new IntradayPickItemDto(
                    i + 1,
                    r.symbol(),
                    r.action(),
                    r.confidence(),
                    c.rankScore(),
                    r.currentPrice(),
                    r.vwap(),
                    r.orbStatus(),
                    r.volumeRatio(),
                    r.entryPrice() != null ? r.entryPrice() : r.currentPrice(),
                    r.stopLoss(),
                    r.target1(),
                    r.target2(),
                    r.quantity(),
                    r.maxRiskAmount(),
                    r.estimatedCharges(),
                    r.why(),
                    news
            ));
        }

        String message = buildSummaryMessage(picks.size(), candidates.size(), scanned, sessionPhase);
        String note = "Best window: 09:30-14:30 IST. Always place SL + Target OCO and square off MIS before 15:15 IST. Verify recentNews before entry.";

        return new IntradayPicksResponse(
                interval.getCode(),
                marketStatus,
                sessionPhase,
                niftyTrend.name(),
                scanned,
                candidates.size(),
                message,
                picks,
                note
        );
    }

    boolean qualifies(IntradayAnalysisResponse r) {
        boolean actionable = r.action() == IntradayAction.BUY_LONG || r.action() == IntradayAction.SELL_SHORT;
        if (!actionable || r.confidence() < MIN_CONFIDENCE || r.quantity() < 1) {
            return false;
        }
        boolean validOrb = "BULLISH_BREAKOUT".equals(r.orbStatus()) || "BEARISH_BREAKDOWN".equals(r.orbStatus());
        if (!validOrb) {
            return false;
        }
        double grossProfitT1 = Math.abs(r.target1() - r.currentPrice()) * r.quantity();
        return grossProfitT1 > 0 && r.estimatedCharges() <= grossProfitT1 * MAX_CHARGES_TO_T1_RATIO;
    }

    double computeRankScore(IntradayAnalysisResponse r, SignalDirection niftyTrend) {
        double score = r.confidence();
        boolean isLong = r.action() == IntradayAction.BUY_LONG;
        boolean alignedWithNifty = (isLong && niftyTrend == SignalDirection.BULLISH)
                || (!isLong && niftyTrend == SignalDirection.BEARISH);
        boolean opposingNifty = (isLong && niftyTrend == SignalDirection.BEARISH)
                || (!isLong && niftyTrend == SignalDirection.BULLISH);

        if (alignedWithNifty) {
            score += 8.0;
        } else if (opposingNifty) {
            score -= 10.0;
        }

        if (r.volumeRatio() >= 1.5) {
            score += 6.0;
        } else if (r.volumeRatio() < 0.7) {
            score -= 5.0;
        }
        return score;
    }

    double resolveMaxRiskAmount(IntradayPickRequest request) {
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

    private String buildSummaryMessage(int returned, int qualified, int scanned, String sessionPhase) {
        if ("OPENING_VOLATILITY".equals(sessionPhase)) {
            return "Opening volatility window (09:15-09:30 IST) - retry after 09:30 IST once Opening Range completes.";
        }
        if ("LATE_SESSION".equals(sessionPhase)) {
            return "Late session (>14:30 IST) - avoid fresh intraday trades near auto-square-off.";
        }
        if (returned == 0) {
            return String.format(Locale.US,
                    "No clean ORB intraday setups qualified out of %d stocks - safer to skip trading right now.",
                    scanned);
        }
        return String.format(Locale.US,
                "Top %d intraday pick(s) from %d qualified out of %d liquid NSE stocks.",
                returned, qualified, scanned);
    }

    private record Candidate(IntradayAnalysisResponse response, double rankScore) {}
}

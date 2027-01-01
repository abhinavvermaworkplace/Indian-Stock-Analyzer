package com.stockanalyzer.service;

import com.stockanalyzer.client.MarketDataClient;
import com.stockanalyzer.client.StockNewsClient;
import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.AnalysisRequest;
import com.stockanalyzer.dto.AnalysisResponse;
import com.stockanalyzer.dto.BacktestDto;
import com.stockanalyzer.dto.CompactAnalysisResponse;
import com.stockanalyzer.dto.IndicatorsDto;
import com.stockanalyzer.exception.InvalidTickerException;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.model.TradeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class StockAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(StockAnalysisService.class);
    private static final String NIFTY_SYMBOL = "^NSEI";
    private static final int MAX_NEWS_ITEMS = 3;

    private final MarketDataClient marketDataClient;
    private final StockNewsClient stockNewsClient;
    private final TechnicalAnalysisEngine technicalAnalysisEngine;
    private final DecisionEngine decisionEngine;
    private final RiskManagementService riskManagementService;
    private final ScenarioPlannerService scenarioPlannerService;
    private final MarketHoursService marketHoursService;
    private final BacktestService backtestService;
    private final AppProperties properties;

    public StockAnalysisService(
            MarketDataClient marketDataClient,
            StockNewsClient stockNewsClient,
            TechnicalAnalysisEngine technicalAnalysisEngine,
            DecisionEngine decisionEngine,
            RiskManagementService riskManagementService,
            ScenarioPlannerService scenarioPlannerService,
            MarketHoursService marketHoursService,
            BacktestService backtestService,
            AppProperties properties) {
        this.marketDataClient = marketDataClient;
        this.stockNewsClient = stockNewsClient;
        this.technicalAnalysisEngine = technicalAnalysisEngine;
        this.decisionEngine = decisionEngine;
        this.riskManagementService = riskManagementService;
        this.scenarioPlannerService = scenarioPlannerService;
        this.marketHoursService = marketHoursService;
        this.backtestService = backtestService;
        this.properties = properties;
    }

    public AnalysisResponse analyze(AnalysisRequest request) {
        String normalizedSymbol = normalizeSymbol(request.symbol());
        double maxRiskAmount = resolveMaxRiskAmount(request);
        Timeframe defaultIntraday = Timeframe.fromIntradayCode(
                properties.yahoo().defaultIntradayInterval(), Timeframe.M15);
        Timeframe intradayInterval = Timeframe.fromIntradayCode(request.interval(), defaultIntraday);

        log.info("Analyzing {} with capital={}, maxRiskAmount={}, intraday={}",
                normalizedSymbol, request.capital(), maxRiskAmount, intradayInterval.getCode());

        MarketDataSnapshot dailyData = marketDataClient.fetchDailyHistory(normalizedSymbol);
        TechnicalSnapshot dailySnapshot = technicalAnalysisEngine.analyze(dailyData);

        TechnicalSnapshot intradaySnapshot = fetchIntradaySafely(normalizedSymbol, intradayInterval);
        SignalDirection niftyTrend = fetchNiftyTrendSafely(normalizedSymbol, dailySnapshot);
        BacktestDto backtest = backtestService.runBacktest(dailyData);

        DecisionEngine.DecisionEvaluation evaluation = decisionEngine.evaluate(
                dailySnapshot, intradaySnapshot, niftyTrend);
        RiskManagementService.RiskCalculationResult riskResult = riskManagementService.calculate(
                dailyData.currentPrice(),
                request.capital(),
                maxRiskAmount,
                dailySnapshot,
                evaluation.decision().status()
        );
        ScenarioPlannerService.ScenarioResult scenarioResult = scenarioPlannerService.buildScenarios(
                dailyData,
                dailySnapshot,
                riskResult.tradePlan(),
                riskResult.sizingNotes()
        );

        IndicatorsDto indicatorsDto = new IndicatorsDto(
                RiskManagementService.round2(dailySnapshot.rsi14()),
                dailySnapshot.macdDirection().name(),
                dailySnapshot.emaCrossoverDirection().name(),
                RiskManagementService.round2(dailySnapshot.volumeRatio()),
                RiskManagementService.round2(dailySnapshot.atr14()),
                RiskManagementService.round2(dailySnapshot.atrPercent()),
                roundNullable(dailySnapshot.sma20()),
                roundNullable(dailySnapshot.sma50()),
                roundNullable(dailySnapshot.sma200()),
                RiskManagementService.round2(dailySnapshot.ema9()),
                RiskManagementService.round2(dailySnapshot.ema21()),
                RiskManagementService.round2(dailySnapshot.macdLine()),
                RiskManagementService.round2(dailySnapshot.macdSignalLine()),
                RiskManagementService.round2(dailySnapshot.macdHistogram()),
                evaluation.intradayTrend().name(),
                RiskManagementService.round2(dailySnapshot.adx14())
        );

        String marketStatus = marketHoursService.getMarketStatus();
        List<String> recentNews = stockNewsClient != null
                ? stockNewsClient.fetchRecentHeadlines(normalizedSymbol, MAX_NEWS_ITEMS)
                : List.of();

        return new AnalysisResponse(
                normalizedSymbol,
                dailyData.exchangeName(),
                dailyData.currency(),
                marketStatus,
                niftyTrend.name(),
                Instant.now(),
                RiskManagementService.round2(dailyData.currentPrice()),
                intradaySnapshot != null ? intradayInterval.getCode() : "unavailable",
                evaluation.decision(),
                riskResult.tradePlan(),
                indicatorsDto,
                backtest,
                scenarioResult.scenarioPlan(),
                recentNews,
                scenarioResult.riskNotes()
        );
    }

    public CompactAnalysisResponse analyzeCompact(AnalysisRequest request) {
        return toCompactResponse(analyze(request));
    }

    public CompactAnalysisResponse toCompactResponse(AnalysisResponse full) {
        TradeAction action = full.decision().status();
        boolean isBuy = action == TradeAction.BUY || action == TradeAction.STRONG_BUY;
        Double entryPrice = isBuy ? full.tradePlan().entryPrice() : null;

        List<String> why = buildShortReasons(full);
        String winRateLabel = formatWinRate(full.backtest());

        return new CompactAnalysisResponse(
                full.symbol(),
                full.marketStatus(),
                full.niftyTrend(),
                action,
                full.decision().confidenceScore(),
                full.indicators().adx14(),
                winRateLabel,
                full.currentPrice(),
                entryPrice,
                full.tradePlan().stopLoss(),
                full.tradePlan().target1(),
                full.tradePlan().target2(),
                full.tradePlan().recommendedQuantity(),
                full.tradePlan().maxRiskAmount(),
                why,
                full.recentNews()
        );
    }

    private String formatWinRate(BacktestDto backtest) {
        if (backtest == null || backtest.totalTrades() == 0 || backtest.winRatePercent() == null) {
            return "N/A (0 trades)";
        }
        return String.format(Locale.US, "%.1f%% (%d/%d)",
                backtest.winRatePercent(), backtest.wins(), backtest.totalTrades());
    }

    private List<String> buildShortReasons(AnalysisResponse full) {
        List<String> reasons = new ArrayList<>();
        IndicatorsDto ind = full.indicators();
        double price = full.currentPrice();

        List<String> belowSmas = new ArrayList<>();
        List<String> aboveSmas = new ArrayList<>();
        if (ind.sma20() != null) {
            (price < ind.sma20() ? belowSmas : aboveSmas).add("20");
        }
        if (ind.sma50() != null) {
            (price < ind.sma50() ? belowSmas : aboveSmas).add("50");
        }
        if (ind.sma200() != null) {
            (price < ind.sma200() ? belowSmas : aboveSmas).add("200");
        }
        if (belowSmas.size() >= 2) {
            reasons.add("Below SMA " + String.join("/", belowSmas));
        } else if (aboveSmas.size() >= 2) {
            reasons.add("Above SMA " + String.join("/", aboveSmas));
        } else {
            reasons.add("EMA 9/21 " + ind.emaCrossover().toLowerCase(Locale.ROOT));
        }

        reasons.add("MACD " + ind.macdSignal().toLowerCase(Locale.ROOT)
                + String.format(Locale.US, ", RSI %.1f", ind.rsi14()));

        if (ind.adx14() > 0 && ind.adx14() < 20.0) {
            reasons.add(String.format(Locale.US, "Sideways market (ADX %.1f)", ind.adx14()));
        } else if (ind.atrPercent() >= properties.risk().highVolatilityAtrPct()) {
            reasons.add(String.format(Locale.US, "High volatility (ATR %.1f%%)", ind.atrPercent()));
        } else if (ind.volumeRatio() >= properties.risk().volumeSpikeThreshold()) {
            reasons.add(String.format(Locale.US, "Volume spike (%.1fx avg)", ind.volumeRatio()));
        } else if (ind.volumeRatio() < 0.7) {
            reasons.add(String.format(Locale.US, "Low volume (%.1fx avg)", ind.volumeRatio()));
        }

        if ("BEARISH".equalsIgnoreCase(full.niftyTrend())) {
            reasons.add("NIFTY 50 trend is bearish");
        }

        if (full.marketStatus().equals(MarketHoursService.STATUS_CLOSED)) {
            reasons.add("Market closed - levels from last close");
        }
        return reasons;
    }

    private SignalDirection fetchNiftyTrendSafely(String symbol, TechnicalSnapshot stockSnapshot) {
        try {
            TechnicalSnapshot niftySnapshot = NIFTY_SYMBOL.equals(symbol)
                    ? stockSnapshot
                    : technicalAnalysisEngine.analyze(marketDataClient.fetchDailyHistory(NIFTY_SYMBOL));

            int votes = 0;
            if (niftySnapshot.emaCrossoverDirection() == SignalDirection.BULLISH) {
                votes++;
            } else if (niftySnapshot.emaCrossoverDirection() == SignalDirection.BEARISH) {
                votes--;
            }
            if (niftySnapshot.sma50() != null) {
                votes += niftySnapshot.latestClose() >= niftySnapshot.sma50() ? 1 : -1;
            }
            if (votes >= 2) {
                return SignalDirection.BULLISH;
            }
            if (votes <= -2) {
                return SignalDirection.BEARISH;
            }
            return SignalDirection.NEUTRAL;
        } catch (Exception ex) {
            log.warn("NIFTY 50 trend check unavailable: {}. Proceeding as NEUTRAL.", ex.getMessage());
            return SignalDirection.NEUTRAL;
        }
    }

    private TechnicalSnapshot fetchIntradaySafely(String symbol, Timeframe interval) {
        try {
            MarketDataSnapshot intradayData = marketDataClient.fetchIntradayHistory(symbol, interval);
            return technicalAnalysisEngine.analyze(intradayData);
        } catch (Exception ex) {
            log.warn("Intraday confirmation unavailable for {} ({}): {}. Continuing with daily analysis.",
                    symbol, interval.getCode(), ex.getMessage());
            return null;
        }
    }

    double resolveMaxRiskAmount(AnalysisRequest request) {
        boolean hasAmount = request.riskAmount() != null;
        boolean hasPercentage = request.riskPercentage() != null;

        if (!hasAmount && !hasPercentage) {
            throw new IllegalArgumentException(
                    "Provide either 'riskAmount' (e.g., 200) or 'riskPercentage' (e.g., 2.0) in the request body."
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

    String normalizeSymbol(String rawSymbol) {
        String symbol = rawSymbol.trim().toUpperCase(Locale.ROOT);
        // Allow NSE (.NS), BSE (.BO), and Indian index tickers (^NSEI, ^BSESN, etc.)
        if (!symbol.startsWith("^") && !symbol.endsWith(".NS") && !symbol.endsWith(".BO")) {
            throw new InvalidTickerException(
                    "Invalid Indian stock ticker '" + rawSymbol
                            + "'. Append '.NS' for NSE (e.g., RELIANCE.NS) or '.BO' for BSE (e.g., TCS.BO)."
            );
        }
        return symbol;
    }

    private Double roundNullable(Double value) {
        return value != null ? RiskManagementService.round2(value) : null;
    }
}

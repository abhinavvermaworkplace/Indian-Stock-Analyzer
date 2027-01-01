package com.stockanalyzer.service;

import com.stockanalyzer.client.MarketDataClient;
import com.stockanalyzer.client.StockNewsClient;
import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.BacktestDto;
import com.stockanalyzer.dto.DecisionDto;
import com.stockanalyzer.dto.SwingPickRequest;
import com.stockanalyzer.dto.SwingPicksResponse;
import com.stockanalyzer.dto.TradePlanDto;
import com.stockanalyzer.model.MarketDataSnapshot;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.model.TradeAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SwingScreenerServiceTest {

    private MarketDataClient marketDataClient;
    private TechnicalAnalysisEngine technicalAnalysisEngine;
    private DecisionEngine decisionEngine;
    private RiskManagementService riskManagementService;
    private BacktestService backtestService;
    private SwingScreenerService screenerService;

    @BeforeEach
    void setUp() {
        marketDataClient = mock(MarketDataClient.class);
        technicalAnalysisEngine = mock(TechnicalAnalysisEngine.class);
        decisionEngine = mock(DecisionEngine.class);
        riskManagementService = mock(RiskManagementService.class);
        backtestService = mock(BacktestService.class);
        AppProperties properties = new AppProperties(
                new AppProperties.YahooProperties("", "", "", 1000, 1000, "1y", "5d", "15m", 300, 60),
                new AppProperties.RiskProperties(1.5, 2.0, 3.0, 4.0, 1.5, 70.0, 30.0, 78.0)
        );
        screenerService = new SwingScreenerService(
                marketDataClient, mock(StockNewsClient.class), technicalAnalysisEngine, decisionEngine,
                riskManagementService, backtestService, new MarketHoursService(), properties
        );
    }

    @Test
    void returnsTopRankedQualifiedPicksOnly() {
        MarketDataSnapshot nifty = dummyData("^NSEI", 24000.0);
        MarketDataSnapshot good1 = dummyData("SBIN.NS", 800.0);
        MarketDataSnapshot good2 = dummyData("INFY.NS", 1500.0);
        MarketDataSnapshot avoid = dummyData("TCS.NS", 3500.0);

        when(marketDataClient.fetchDailyHistory("^NSEI")).thenReturn(nifty);
        when(marketDataClient.fetchDailyHistory("SBIN.NS")).thenReturn(good1);
        when(marketDataClient.fetchDailyHistory("INFY.NS")).thenReturn(good2);
        when(marketDataClient.fetchDailyHistory("TCS.NS")).thenReturn(avoid);

        TechnicalSnapshot niftySnap = dummySnap("^NSEI", 24000.0, 2.0, 24.0, SignalDirection.BULLISH);
        TechnicalSnapshot sbinSnap = dummySnap("SBIN.NS", 800.0, 2.0, 30.0, SignalDirection.BULLISH);
        TechnicalSnapshot infySnap = dummySnap("INFY.NS", 1500.0, 1.8, 26.0, SignalDirection.BULLISH);
        TechnicalSnapshot tcsSnap = dummySnap("TCS.NS", 3500.0, 1.9, 18.0, SignalDirection.BEARISH);

        when(technicalAnalysisEngine.analyze(nifty)).thenReturn(niftySnap);
        when(technicalAnalysisEngine.analyze(good1)).thenReturn(sbinSnap);
        when(technicalAnalysisEngine.analyze(good2)).thenReturn(infySnap);
        when(technicalAnalysisEngine.analyze(avoid)).thenReturn(tcsSnap);

        when(decisionEngine.evaluate(eq(sbinSnap), eq(null), any()))
                .thenReturn(new DecisionEngine.DecisionEvaluation(new DecisionDto(TradeAction.BUY, 72, List.of()), SignalDirection.NEUTRAL));
        when(decisionEngine.evaluate(eq(infySnap), eq(null), any()))
                .thenReturn(new DecisionEngine.DecisionEvaluation(new DecisionDto(TradeAction.STRONG_BUY, 80, List.of()), SignalDirection.NEUTRAL));
        when(decisionEngine.evaluate(eq(tcsSnap), eq(null), any()))
                .thenReturn(new DecisionEngine.DecisionEvaluation(new DecisionDto(TradeAction.AVOID, 25, List.of()), SignalDirection.NEUTRAL));

        when(riskManagementService.calculate(eq(800.0), eq(20000.0), eq(500.0), eq(sbinSnap), eq(TradeAction.BUY)))
                .thenReturn(new RiskManagementService.RiskCalculationResult(
                        new TradePlanDto(800, 776, 848, 872, "1:2", 20, 500, 16000, 480), List.of()));
        when(riskManagementService.calculate(eq(1500.0), eq(20000.0), eq(500.0), eq(infySnap), eq(TradeAction.STRONG_BUY)))
                .thenReturn(new RiskManagementService.RiskCalculationResult(
                        new TradePlanDto(1500, 1460, 1580, 1620, "1:2", 12, 500, 18000, 480), List.of()));

        when(backtestService.runBacktest(good1)).thenReturn(new BacktestDto(6, 4, 2, 66.7, 3.1));
        when(backtestService.runBacktest(good2)).thenReturn(new BacktestDto(8, 5, 3, 62.5, 2.8));

        SwingPickRequest req = new SwingPickRequest(20000.0, 500.0, null, 2, List.of("SBIN", "INFY", "TCS"));
        SwingPicksResponse response = screenerService.findTopPicks(req);

        assertThat(response.scannedCount()).isEqualTo(3);
        assertThat(response.qualifiedCount()).isEqualTo(2);
        assertThat(response.picks()).hasSize(2);
        assertThat(response.picks().get(0).symbol()).isEqualTo("INFY.NS");
        assertThat(response.picks().get(0).rank()).isEqualTo(1);
        assertThat(response.picks().get(1).symbol()).isEqualTo("SBIN.NS");
        assertThat(response.picks().get(1).rank()).isEqualTo(2);
    }

    @Test
    void returnsEmptyPicksWhenNoStocksQualify() {
        MarketDataSnapshot nifty = dummyData("^NSEI", 22000.0);
        MarketDataSnapshot stock = dummyData("RELIANCE.NS", 1230.0);

        when(marketDataClient.fetchDailyHistory("^NSEI")).thenReturn(nifty);
        when(marketDataClient.fetchDailyHistory("RELIANCE.NS")).thenReturn(stock);

        TechnicalSnapshot niftySnap = dummySnap("^NSEI", 22000.0, 2.0, 30.0, SignalDirection.BEARISH);
        TechnicalSnapshot stockSnap = dummySnap("RELIANCE.NS", 1230.0, 2.0, 30.0, SignalDirection.BEARISH);

        when(technicalAnalysisEngine.analyze(nifty)).thenReturn(niftySnap);
        when(technicalAnalysisEngine.analyze(stock)).thenReturn(stockSnap);
        when(decisionEngine.evaluate(eq(stockSnap), eq(null), any()))
                .thenReturn(new DecisionEngine.DecisionEvaluation(new DecisionDto(TradeAction.AVOID, 28, List.of()), SignalDirection.NEUTRAL));

        SwingPicksResponse response = screenerService.findTopPicks(
                new SwingPickRequest(10000.0, 500.0, null, 2, List.of("RELIANCE.NS")));

        assertThat(response.picks()).isEmpty();
        assertThat(response.qualifiedCount()).isZero();
        assertThat(response.niftyTrend()).isEqualTo("BEARISH");
        assertThat(response.message()).contains("staying in cash");
    }

    private MarketDataSnapshot dummyData(String symbol, double price) {
        return new MarketDataSnapshot(symbol, "INR", "NSI", Timeframe.D1, price, Instant.now(), List.of());
    }

    private TechnicalSnapshot dummySnap(String symbol, double price, double atrPct, double adx, SignalDirection dir) {
        double smaOffset = dir == SignalDirection.BEARISH ? 20.0 : -20.0;
        return new TechnicalSnapshot(
                symbol, Timeframe.D1, price, 240, List.of(),
                58.0, 2.0, 1.0, 1.0, dir,
                price + 5, price - 5, dir,
                price + smaOffset * 0.5, price + smaOffset, price + smaOffset * 2.0,
                price * (atrPct / 100.0), atrPct, 1.2, false, adx, 25.0, 12.0
        );
    }
}

package com.stockanalyzer.intraday.service;

import com.stockanalyzer.client.StockNewsClient;
import com.stockanalyzer.intraday.dto.IntradayAction;
import com.stockanalyzer.intraday.dto.IntradayAnalysisResponse;
import com.stockanalyzer.intraday.dto.IntradayPickRequest;
import com.stockanalyzer.intraday.dto.IntradayPicksResponse;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.service.MarketHoursService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IntradayScreenerServiceTest {

    private IntradayAnalysisService analysisService;
    private IntradayScreenerService screenerService;

    @BeforeEach
    void setUp() {
        analysisService = mock(IntradayAnalysisService.class);
        when(analysisService.resolveSessionPhase(any())).thenReturn("PRIME_SESSION");
        screenerService = new IntradayScreenerService(
                analysisService, new MarketHoursService(), mock(StockNewsClient.class));
    }

    @Test
    void ranksNiftyAlignedBreakoutAboveCounterTrendAndFiltersWait() {
        when(analysisService.fetchNiftyIntradayTrendSafely(eq(""), eq(Timeframe.M15), eq(null)))
                .thenReturn(SignalDirection.BULLISH);

        IntradayAnalysisResponse alignedLong = buildResp(
                "INFY.NS", IntradayAction.BUY_LONG, 74, "BULLISH_BREAKOUT", 1.8, 1500.0, 1515.0, 10, 22.0);
        IntradayAnalysisResponse counterShort = buildResp(
                "SBIN.NS", IntradayAction.SELL_SHORT, 69, "BEARISH_BREAKDOWN", 2.0, 1070.0, 1060.0, 15, 22.0);
        IntradayAnalysisResponse waitInside = buildResp(
                "TCS.NS", IntradayAction.WAIT, 72, "INSIDE_RANGE", 1.0, 2500.0, 2520.0, 0, 0.0);

        when(analysisService.analyzeForScreener(eq("INFY.NS"), anyDouble(), anyDouble(), eq(Timeframe.M15), any()))
                .thenReturn(alignedLong);
        when(analysisService.analyzeForScreener(eq("SBIN.NS"), anyDouble(), anyDouble(), eq(Timeframe.M15), any()))
                .thenReturn(counterShort);
        when(analysisService.analyzeForScreener(eq("TCS.NS"), anyDouble(), anyDouble(), eq(Timeframe.M15), any()))
                .thenReturn(waitInside);

        IntradayPicksResponse response = screenerService.findTopPicks(
                new IntradayPickRequest(20000.0, 200.0, null, "15m", 2, List.of("SBIN", "TCS", "INFY")));

        assertThat(response.scannedCount()).isEqualTo(3);
        assertThat(response.qualifiedCount()).isEqualTo(2);
        assertThat(response.picks()).hasSize(2);
        assertThat(response.picks().get(0).symbol()).isEqualTo("INFY.NS");
        assertThat(response.picks().get(0).rank()).isEqualTo(1);
        assertThat(response.picks().get(1).symbol()).isEqualTo("SBIN.NS");
    }

    @Test
    void rejectsTradeWhenChargesEatMoreThanFortyPercentOfTarget1() {
        IntradayAnalysisResponse chargeHeavy = buildResp(
                "ITC.NS", IntradayAction.BUY_LONG, 78, "BULLISH_BREAKOUT", 1.9, 400.0, 401.0, 20, 15.0);
        // Gross profit T1 = 20, charges = 15 (75% > 40%) -> rejected
        assertThat(screenerService.qualifies(chargeHeavy)).isFalse();
    }

    private IntradayAnalysisResponse buildResp(
            String symbol, IntradayAction action, int confidence, String orbStatus,
            double volRatio, double price, double target1, int qty, double charges) {
        return new IntradayAnalysisResponse(
                symbol, "15m", "OPEN", "PRIME_SESSION", "BULLISH",
                action, confidence, price, price - 1.0, orbStatus,
                price - 2.0, price - 5.0, 60.0, 2.0, volRatio,
                qty > 0 ? price : null, price - 3.0, target1, target1 + 3.0,
                qty, 200.0, charges, "Square off before 15:15 IST",
                List.of("ORB signal"), List.of()
        );
    }
}

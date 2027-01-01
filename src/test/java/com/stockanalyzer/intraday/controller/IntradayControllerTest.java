package com.stockanalyzer.intraday.controller;

import com.stockanalyzer.exception.GlobalExceptionHandler;
import com.stockanalyzer.intraday.dto.IntradayAction;
import com.stockanalyzer.intraday.dto.IntradayAnalysisRequest;
import com.stockanalyzer.intraday.dto.IntradayAnalysisResponse;
import com.stockanalyzer.intraday.dto.IntradayPickItemDto;
import com.stockanalyzer.intraday.dto.IntradayPickRequest;
import com.stockanalyzer.intraday.dto.IntradayPicksResponse;
import com.stockanalyzer.intraday.service.IntradayAnalysisService;
import com.stockanalyzer.intraday.service.IntradayScreenerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IntradayController.class)
@Import(GlobalExceptionHandler.class)
class IntradayControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IntradayAnalysisService intradayAnalysisService;

    @MockitoBean
    private IntradayScreenerService intradayScreenerService;

    @Test
    void analyzeIntradayReturnsStructuredPlan() throws Exception {
        var mockResp = new IntradayAnalysisResponse(
                "SBIN.NS", "15m", "OPEN", "PRIME_SESSION", "BULLISH",
                IntradayAction.BUY_LONG, 78, 845.0, 840.2, "BULLISH_BREAKOUT",
                843.0, 836.5, 62.0, 3.2, 1.7,
                845.0, 840.2, 852.2, 857.0, 40, 200.0, 29.5,
                "Square off before 15:15 IST",
                List.of("Above VWAP (840.20)", "ORB breakout above 843.00"),
                List.of("SBI update - Mint (01 Jan 2027)")
        );

        when(intradayAnalysisService.analyze(any(IntradayAnalysisRequest.class))).thenReturn(mockResp);

        mockMvc.perform(post("/api/v1/intraday/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symbol": "SBIN.NS",
                                  "capital": 35000,
                                  "riskAmount": 200,
                                  "interval": "15m"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("SBIN.NS"))
                .andExpect(jsonPath("$.action").value("BUY_LONG"))
                .andExpect(jsonPath("$.orbStatus").value("BULLISH_BREAKOUT"))
                .andExpect(jsonPath("$.vwap").value(840.2))
                .andExpect(jsonPath("$.quantity").value(40))
                .andExpect(jsonPath("$.estimatedCharges").value(29.5));
    }

    @Test
    void topPicksIntradayReturnsRankedSetups() throws Exception {
        var resp = new IntradayPicksResponse(
                "15m", "OPEN", "PRIME_SESSION", "BULLISH", 25, 2,
                "Top 2 intraday pick(s) from 2 qualified out of 25 liquid NSE stocks.",
                List.of(new IntradayPickItemDto(
                        1, "INFY.NS", IntradayAction.BUY_LONG, 76, 90.0,
                        1520.0, 1514.0, "BULLISH_BREAKOUT", 1.9,
                        1520.0, 1514.0, 1529.0, 1535.0, 13, 200.0, 22.0,
                        List.of("Above VWAP", "ORB breakout"), List.of("Infosys update - Mint")
                )),
                "Best window: 09:30-14:30 IST"
        );

        when(intradayScreenerService.findTopPicks(any(IntradayPickRequest.class))).thenReturn(resp);

        mockMvc.perform(post("/api/v1/intraday/top-picks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "capital": 20000,
                                  "riskAmount": 200,
                                  "interval": "15m",
                                  "limit": 2
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.picks[0].symbol").value("INFY.NS"))
                .andExpect(jsonPath("$.picks[0].action").value("BUY_LONG"))
                .andExpect(jsonPath("$.picks[0].rank").value(1));
    }
}

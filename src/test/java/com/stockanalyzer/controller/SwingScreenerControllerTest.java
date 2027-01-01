package com.stockanalyzer.controller;

import com.stockanalyzer.dto.SwingPickItemDto;
import com.stockanalyzer.dto.SwingPickRequest;
import com.stockanalyzer.dto.SwingPicksResponse;
import com.stockanalyzer.exception.GlobalExceptionHandler;
import com.stockanalyzer.model.TradeAction;
import com.stockanalyzer.service.SwingScreenerService;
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

@WebMvcTest(SwingScreenerController.class)
@Import(GlobalExceptionHandler.class)
class SwingScreenerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SwingScreenerService swingScreenerService;

    @Test
    void topPicksReturnsRankedList() throws Exception {
        SwingPicksResponse mockResponse = new SwingPicksResponse(
                "CLOSED",
                "BULLISH",
                25,
                3,
                "Top 2 swing pick(s) from 3 qualified out of 25 liquid NSE stocks.",
                List.of(new SwingPickItemDto(
                        1, "SBIN.NS", TradeAction.BUY, 74, 80.5, 29.1, "62.5% (5/8)",
                        845.2, 845.2, 818.0, 899.6, 926.8, 18, 15213.6, 500.0,
                        List.of("Above SMA 20/50/200", "Strong trend (ADX 29.1)"),
                        List.of("SBI posts strong credit growth - Mint (01 Jan 2027)")
                )),
                "Swing screener only."
        );

        when(swingScreenerService.findTopPicks(any(SwingPickRequest.class))).thenReturn(mockResponse);

        mockMvc.perform(post("/api/v1/swing/top-picks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "capital": 20000,
                                  "riskAmount": 500,
                                  "limit": 2
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.niftyTrend").value("BULLISH"))
                .andExpect(jsonPath("$.picks[0].symbol").value("SBIN.NS"))
                .andExpect(jsonPath("$.picks[0].rank").value(1))
                .andExpect(jsonPath("$.picks[0].quantity").value(18));
    }

    @Test
    void topPicksRejectsLimitAboveFive() throws Exception {
        mockMvc.perform(post("/api/v1/swing/top-picks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "capital": 20000,
                                  "riskAmount": 500,
                                  "limit": 10
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }
}

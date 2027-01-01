package com.stockanalyzer.controller;

import com.stockanalyzer.dto.AnalysisRequest;
import com.stockanalyzer.dto.AnalysisResponse;
import com.stockanalyzer.dto.BacktestDto;
import com.stockanalyzer.dto.CompactAnalysisResponse;
import com.stockanalyzer.dto.DecisionDto;
import com.stockanalyzer.dto.IndicatorsDto;
import com.stockanalyzer.dto.ScenarioPlanDto;
import com.stockanalyzer.dto.TradePlanDto;
import com.stockanalyzer.exception.GlobalExceptionHandler;
import com.stockanalyzer.exception.InvalidTickerException;
import com.stockanalyzer.exception.RateLimitExceededException;
import com.stockanalyzer.model.TradeAction;
import com.stockanalyzer.service.StockAnalysisService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StockAnalysisController.class)
@Import(GlobalExceptionHandler.class)
class StockAnalysisControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StockAnalysisService stockAnalysisService;

    @Test
    void analyzeReturnsCompactJsonByDefaultWithExplicitNullEntryOnAvoid() throws Exception {
        CompactAnalysisResponse compact = new CompactAnalysisResponse(
                "CUPID.NS",
                "CLOSED",
                "NEUTRAL",
                TradeAction.AVOID,
                29,
                32.4,
                "40.0% (2/5)",
                210.21,
                null,
                156.88,
                316.87,
                370.20,
                0,
                1000.0,
                List.of("Below SMA 20/50/200", "MACD bearish, RSI 21.1", "High volatility (ATR 16.9%)"),
                List.of("Cupid share price update - Mint (01 Jan 2027)")
        );

        when(stockAnalysisService.analyzeCompact(any(AnalysisRequest.class))).thenReturn(compact);

        mockMvc.perform(post("/api/v1/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symbol": "CUPID.NS",
                                  "capital": 10000,
                                  "riskAmount": 1000,
                                  "interval": "5m"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("CUPID.NS"))
                .andExpect(jsonPath("$.marketStatus").value("CLOSED"))
                .andExpect(jsonPath("$.niftyTrend").value("NEUTRAL"))
                .andExpect(jsonPath("$.adx14").value(32.4))
                .andExpect(jsonPath("$.winRate").value("40.0% (2/5)"))
                .andExpect(jsonPath("$.action").value("AVOID"))
                .andExpect(jsonPath("$.confidence").value(29))
                .andExpect(jsonPath("$.entryPrice").isEmpty())
                .andExpect(jsonPath("$.quantity").value(0))
                .andExpect(jsonPath("$.maxRiskAmount").value(1000.0))
                .andExpect(jsonPath("$.why").isArray());
    }

    @Test
    void analyzeReturnsFullJsonWhenDetailFullRequested() throws Exception {
        AnalysisResponse mockResponse = new AnalysisResponse(
                "RELIANCE.NS",
                "NSI",
                "INR",
                "OPEN",
                "BULLISH",
                Instant.parse("2027-01-01T10:00:00Z"),
                1295.50,
                "15m",
                new DecisionDto(TradeAction.BUY, 72, List.of("EMA 9 crossed above EMA 21")),
                new TradePlanDto(1295.50, 1265.50, 1355.50, 1385.50, "1:2", 6, 200.0, 7773.0, 180.0),
                new IndicatorsDto(56.4, "BULLISH", "BULLISH", 1.85, 20.0, 1.54,
                        1270.0, 1255.0, 1230.0, 1285.0, 1272.0, 8.2, 5.1, 3.1, "BULLISH", 28.5),
                new BacktestDto(8, 5, 3, 62.5, 2.4),
                new ScenarioPlanDto("INR 1320 - 1385", "INR 1245 - 1265",
                        1250.0, 1360.0, 1290.0, 1265.50, List.of("Earnings volatility")),
                List.of("Reliance Q3 update - CNBC (01 Jan 2027)"),
                "Setup invalidates below INR 1265.50."
        );

        when(stockAnalysisService.analyze(any(AnalysisRequest.class))).thenReturn(mockResponse);

        mockMvc.perform(post("/api/v1/analyze?detail=full")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symbol": "RELIANCE.NS",
                                  "capital": 10000,
                                  "riskPercentage": 2.0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("RELIANCE.NS"))
                .andExpect(jsonPath("$.marketStatus").value("OPEN"))
                .andExpect(jsonPath("$.niftyTrend").value("BULLISH"))
                .andExpect(jsonPath("$.indicators.adx14").value(28.5))
                .andExpect(jsonPath("$.backtest.winRatePercent").value(62.5))
                .andExpect(jsonPath("$.decision.status").value("BUY"))
                .andExpect(jsonPath("$.tradePlan.recommendedQuantity").value(6))
                .andExpect(jsonPath("$.indicators.macdSignal").value("BULLISH"));
    }

    @Test
    void analyzeReturnsBadRequestOnValidationErrors() throws Exception {
        mockMvc.perform(post("/api/v1/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symbol": "",
                                  "capital": -500,
                                  "riskPercentage": 25.0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void analyzeReturnsBadRequestOnInvalidTicker() throws Exception {
        when(stockAnalysisService.analyzeCompact(any(AnalysisRequest.class)))
                .thenThrow(new InvalidTickerException("Invalid Indian stock ticker 'RELIANCE'"));

        mockMvc.perform(post("/api/v1/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symbol": "RELIANCE",
                                  "capital": 10000,
                                  "riskAmount": 200
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_TICKER"));
    }

    @Test
    void analyzeReturnsMethodNotAllowedForGet() throws Exception {
        mockMvc.perform(get("/api/v1/analyze"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void analyzeReturnsTooManyRequestsOnRateLimit() throws Exception {
        when(stockAnalysisService.analyzeCompact(any(AnalysisRequest.class)))
                .thenThrow(new RateLimitExceededException("Rate limit reached"));

        mockMvc.perform(post("/api/v1/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symbol": "RELIANCE.NS",
                                  "capital": 10000,
                                  "riskAmount": 200
                                }
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("RATE_LIMIT_EXCEEDED"));
    }
}

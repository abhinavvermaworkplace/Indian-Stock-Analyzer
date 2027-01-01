package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.dto.AnalysisRequest;
import com.stockanalyzer.dto.AnalysisResponse;
import com.stockanalyzer.dto.BacktestDto;
import com.stockanalyzer.dto.CompactAnalysisResponse;
import com.stockanalyzer.dto.DecisionDto;
import com.stockanalyzer.dto.IndicatorsDto;
import com.stockanalyzer.dto.ScenarioPlanDto;
import com.stockanalyzer.dto.TradePlanDto;
import com.stockanalyzer.model.TradeAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StockAnalysisServiceTest {

    private StockAnalysisService service;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.YahooProperties("", "", "", 1000, 1000, "1y", "5d", "15m", 300, 60),
                new AppProperties.RiskProperties(1.5, 2.0, 3.0, 4.0, 1.5, 70.0, 30.0, 78.0)
        );
        service = new StockAnalysisService(null, null, null, null, null, null, new MarketHoursService(), null, properties);
    }

    @Test
    void resolvesDirectRiskAmount() {
        var req = new AnalysisRequest("RELIANCE.NS", 10_000.0, 250.0, null, "15m");
        assertThat(service.resolveMaxRiskAmount(req)).isEqualTo(250.0);
    }

    @Test
    void resolvesRiskPercentageWhenAmountNotProvided() {
        var req = new AnalysisRequest("RELIANCE.NS", 10_000.0, null, 2.5, "15m");
        assertThat(service.resolveMaxRiskAmount(req)).isEqualTo(250.0);
    }

    @Test
    void rejectsWhenNeitherRiskFieldProvided() {
        var req = new AnalysisRequest("RELIANCE.NS", 10_000.0, null, null, "15m");
        assertThatThrownBy(() -> service.resolveMaxRiskAmount(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Provide either 'riskAmount'");
    }

    @Test
    void rejectsWhenBothRiskFieldsProvided() {
        var req = new AnalysisRequest("RELIANCE.NS", 10_000.0, 200.0, 2.0, "15m");
        assertThatThrownBy(() -> service.resolveMaxRiskAmount(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not both");
    }

    @Test
    void rejectsWhenRiskAmountExceedsCapital() {
        var req = new AnalysisRequest("RELIANCE.NS", 1_000.0, 1_500.0, null, "15m");
        assertThatThrownBy(() -> service.resolveMaxRiskAmount(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot exceed capital");
    }

    @Test
    void toCompactResponseHidesEntryForAvoidAndIncludesNiftyAdxAndWinRate() {
        AnalysisResponse full = new AnalysisResponse(
                "CUPID.NS", "NSI", "INR", "CLOSED", "BEARISH",
                Instant.parse("2027-01-01T11:16:00Z"),
                210.21, "5m",
                new DecisionDto(TradeAction.AVOID, 29, List.of("long rationale")),
                new TradePlanDto(210.21, 156.88, 316.87, 370.20, "1:2", 0, 1000.0, 0.0, 0.0),
                new IndicatorsDto(21.13, "BEARISH", "BEARISH", 9.97, 35.55, 16.91,
                        402.16, 375.58, 240.84, 319.23, 367.22, -33.06, -4.30, -28.76, "BEARISH", 32.4),
                new BacktestDto(5, 2, 3, 40.0, -1.25),
                new ScenarioPlanDto("up", "down", 166.85, 475.0, 229.45, 156.88, List.of("risk")),
                List.of("Cupid stock falls sharply - ET (01 Jan 2027)"),
                "notes"
        );

        CompactAnalysisResponse compact = service.toCompactResponse(full);

        assertThat(compact.marketStatus()).isEqualTo("CLOSED");
        assertThat(compact.niftyTrend()).isEqualTo("BEARISH");
        assertThat(compact.adx14()).isEqualTo(32.4);
        assertThat(compact.winRate()).isEqualTo("40.0% (2/5)");
        assertThat(compact.action()).isEqualTo(TradeAction.AVOID);
        assertThat(compact.entryPrice()).isNull();
        assertThat(compact.quantity()).isZero();
        assertThat(compact.why()).contains(
                "Below SMA 20/50/200",
                "MACD bearish, RSI 21.1",
                "High volatility (ATR 16.9%)",
                "NIFTY 50 trend is bearish",
                "Market closed - levels from last close"
        );
        assertThat(compact.recentNews()).containsExactly("Cupid stock falls sharply - ET (01 Jan 2027)");
    }
}

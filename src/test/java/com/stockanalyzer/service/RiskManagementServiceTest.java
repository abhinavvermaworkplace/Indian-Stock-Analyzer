package com.stockanalyzer.service;

import com.stockanalyzer.config.AppProperties;
import com.stockanalyzer.model.SignalDirection;
import com.stockanalyzer.model.TechnicalSnapshot;
import com.stockanalyzer.model.Timeframe;
import com.stockanalyzer.model.TradeAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RiskManagementServiceTest {

    private RiskManagementService riskService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.YahooProperties("", "", "", 1000, 1000, "1y", "5d", "15m", 300, 60),
                new AppProperties.RiskProperties(1.5, 2.0, 3.0, 4.0, 1.5, 70.0, 30.0, 78.0)
        );
        riskService = new RiskManagementService(properties);
    }

    @Test
    void calculatesAtrStopTargetsAndRiskBasedQuantity() {
        TechnicalSnapshot snapshot = snapshotWithAtr(1000.0, 20.0);

        // Capital 50,000, maxRiskBudget = 1,000. Stop distance = 1.5 * 20 = 30 => qty = floor(1000/30) = 33
        var result = riskService.calculate(1000.0, 50_000.0, 1_000.0, snapshot, TradeAction.BUY);
        var plan = result.tradePlan();

        assertThat(plan.entryPrice()).isEqualTo(1000.0);
        assertThat(plan.stopLoss()).isEqualTo(970.0);
        assertThat(plan.target1()).isEqualTo(1060.0);
        assertThat(plan.target2()).isEqualTo(1090.0);
        assertThat(plan.riskRewardRatio()).isEqualTo("1:2");
        assertThat(plan.maxRiskAmount()).isEqualTo(1000.0);
        assertThat(plan.recommendedQuantity()).isEqualTo(33);
        assertThat(plan.capitalRequired()).isEqualTo(33_000.0);
        assertThat(plan.estimatedLossAtStop()).isEqualTo(990.0);
    }

    @Test
    void capsQuantityByAvailableCapital() {
        TechnicalSnapshot snapshot = snapshotWithAtr(1000.0, 10.0);

        // Risk allows floor(500 / 15) = 33 shares, but capital 5,000 only affords 5 shares.
        var result = riskService.calculate(1000.0, 5_000.0, 500.0, snapshot, TradeAction.STRONG_BUY);

        assertThat(result.tradePlan().recommendedQuantity()).isEqualTo(5);
        assertThat(result.sizingNotes()).anyMatch(note -> note.contains("capped by available capital"));
    }

    @Test
    void returnsZeroQuantityForWaitOrAvoidActions() {
        TechnicalSnapshot snapshot = snapshotWithAtr(1000.0, 15.0);

        var result = riskService.calculate(1000.0, 100_000.0, 2_000.0, snapshot, TradeAction.WAIT);

        assertThat(result.tradePlan().recommendedQuantity()).isZero();
        assertThat(result.tradePlan().capitalRequired()).isZero();
        assertThat(result.tradePlan().stopLoss()).isEqualTo(977.5);
    }

    private TechnicalSnapshot snapshotWithAtr(double close, double atr) {
        return new TechnicalSnapshot(
                "RELIANCE.NS", Timeframe.D1, close, 200, List.of(),
                55.0, 2.0, 1.0, 1.0, SignalDirection.BULLISH,
                close + 5, close - 5, SignalDirection.BULLISH,
                close - 10, close - 20, close - 50,
                atr, (atr / close) * 100.0, 1.4, false, 28.0, 22.0, 14.0
        );
    }
}

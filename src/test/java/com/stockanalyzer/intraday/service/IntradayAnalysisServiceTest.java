package com.stockanalyzer.intraday.service;

import com.stockanalyzer.intraday.dto.IntradayAction;
import com.stockanalyzer.model.SignalDirection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class IntradayAnalysisServiceTest {

    private IntradayAnalysisService service;

    @BeforeEach
    void setUp() {
        service = new IntradayAnalysisService(null, null, null, null);
    }

    @Test
    void triggersBuyLongOnStrongBullishIntradayConfluence() {
        var metrics = new IntradayIndicatorService.IntradayMetrics(
                LocalDate.of(2027, 1, 1), 520.0, 514.0, 518.0, 510.0,
                "BULLISH_BREAKOUT", 518.5, 515.0, SignalDirection.BULLISH,
                61.0, 2.5, 1.8, 12
        );

        var eval = service.evaluateSetup(metrics, SignalDirection.BULLISH, "PRIME_SESSION");

        assertThat(eval.action()).isEqualTo(IntradayAction.BUY_LONG);
        assertThat(eval.confidence()).isGreaterThanOrEqualTo(68);
    }

    @Test
    void triggersSellShortWithInvertedConvictionOnBearishConfluence() {
        var metrics = new IntradayIndicatorService.IntradayMetrics(
                LocalDate.of(2027, 1, 1), 500.0, 508.0, 510.0, 504.0,
                "BEARISH_BREAKDOWN", 502.0, 506.0, SignalDirection.BEARISH,
                38.0, 2.5, 1.9, 12
        );

        var eval = service.evaluateSetup(metrics, SignalDirection.BEARISH, "PRIME_SESSION");

        assertThat(eval.action()).isEqualTo(IntradayAction.SELL_SHORT);
        assertThat(eval.confidence()).isGreaterThanOrEqualTo(68);
    }

    @Test
    void guardsAgainstOpeningVolatilityAndLateSessionEntries() {
        var bullish = new IntradayIndicatorService.IntradayMetrics(
                LocalDate.of(2027, 1, 1), 520.0, 514.0, 518.0, 510.0,
                "BULLISH_BREAKOUT", 518.5, 515.0, SignalDirection.BULLISH,
                61.0, 2.5, 1.8, 12
        );

        assertThat(service.evaluateSetup(bullish, SignalDirection.BULLISH, "OPENING_VOLATILITY").action())
                .isEqualTo(IntradayAction.WAIT);
        assertThat(service.evaluateSetup(bullish, SignalDirection.BULLISH, "LATE_SESSION").action())
                .isEqualTo(IntradayAction.AVOID);
    }

    @Test
    void detectsSessionPhasesInIstCorrectly() {
        // Friday 2027-01-01
        assertThat(service.resolveSessionPhase(Instant.parse("2027-01-01T03:50:00Z"))).isEqualTo("OPENING_VOLATILITY"); // 09:20 IST
        assertThat(service.resolveSessionPhase(Instant.parse("2027-01-01T05:00:00Z"))).isEqualTo("PRIME_SESSION");      // 10:30 IST
        assertThat(service.resolveSessionPhase(Instant.parse("2027-01-01T09:15:00Z"))).isEqualTo("LATE_SESSION");       // 14:45 IST
        assertThat(service.resolveSessionPhase(Instant.parse("2027-01-01T10:30:00Z"))).isEqualTo("CLOSED");             // 16:00 IST
    }

    @Test
    void estimatesRealisticMisRoundTripCharges() {
        double charges = service.estimateIntradayCharges(1000.0, 10);
        assertThat(charges).isPositive().isLessThan(30.0);
        assertThat(service.estimateIntradayCharges(1000.0, 0)).isZero();
    }
}

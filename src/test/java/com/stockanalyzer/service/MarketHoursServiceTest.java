package com.stockanalyzer.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class MarketHoursServiceTest {

    private final MarketHoursService service = new MarketHoursService();

    @Test
    void returnsOpenDuringWeekdayNseHours() {
        // Friday, 2027-01-01 10:30 IST = 05:00 UTC
        assertThat(service.getMarketStatus(Instant.parse("2027-01-01T05:00:00Z")))
                .isEqualTo(MarketHoursService.STATUS_OPEN);
    }

    @Test
    void returnsClosedAfterNseClose() {
        // Friday, 2027-01-01 16:00 IST = 10:30 UTC
        assertThat(service.getMarketStatus(Instant.parse("2027-01-01T10:30:00Z")))
                .isEqualTo(MarketHoursService.STATUS_CLOSED);
    }

    @Test
    void returnsClosedOnWeekend() {
        // Saturday, 2027-01-02 11:00 IST = 05:30 UTC
        assertThat(service.getMarketStatus(Instant.parse("2027-01-02T05:30:00Z")))
                .isEqualTo(MarketHoursService.STATUS_CLOSED);
    }
}

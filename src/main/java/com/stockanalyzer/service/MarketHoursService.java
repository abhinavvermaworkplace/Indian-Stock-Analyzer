package com.stockanalyzer.service;

import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

@Service
public class MarketHoursService {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_CLOSED = "CLOSED";

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalTime NSE_OPEN = LocalTime.of(9, 15);
    private static final LocalTime NSE_CLOSE = LocalTime.of(15, 30);

    public String getMarketStatus() {
        return getMarketStatus(Instant.now());
    }

    /**
     * Checks regular NSE/BSE cash equity session hours (Mon-Fri, 09:15-15:30 IST).
     * Exchange-specific public holidays are not tracked locally.
     */
    public String getMarketStatus(Instant instant) {
        ZonedDateTime nowIst = instant.atZone(IST);
        DayOfWeek day = nowIst.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            return STATUS_CLOSED;
        }
        LocalTime time = nowIst.toLocalTime();
        boolean withinHours = !time.isBefore(NSE_OPEN) && !time.isAfter(NSE_CLOSE);
        return withinHours ? STATUS_OPEN : STATUS_CLOSED;
    }
}

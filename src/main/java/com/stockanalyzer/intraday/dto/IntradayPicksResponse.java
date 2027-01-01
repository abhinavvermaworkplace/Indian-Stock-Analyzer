package com.stockanalyzer.intraday.dto;

import java.util.List;

public record IntradayPicksResponse(
        String interval,
        String marketStatus,
        String sessionPhase,
        String niftyIntradayTrend,
        int scannedCount,
        int qualifiedCount,
        String message,
        List<IntradayPickItemDto> picks,
        String note
) {}

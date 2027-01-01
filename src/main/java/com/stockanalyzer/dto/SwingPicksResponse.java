package com.stockanalyzer.dto;

import java.util.List;

public record SwingPicksResponse(
        String marketStatus,
        String niftyTrend,
        int scannedCount,
        int qualifiedCount,
        String message,
        List<SwingPickItemDto> picks,
        String note
) {}

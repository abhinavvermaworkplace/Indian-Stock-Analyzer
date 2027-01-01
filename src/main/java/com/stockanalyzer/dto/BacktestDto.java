package com.stockanalyzer.dto;

public record BacktestDto(
        int totalTrades,
        int wins,
        int losses,
        Double winRatePercent,
        double avgReturnPercent
) {}

package com.stockanalyzer.intraday.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record IntradayPickRequest(
        @NotNull(message = "Capital is required")
        @DecimalMin(value = "100.0", message = "Capital must be at least 100")
        @DecimalMax(value = "1000000000.0", message = "Capital exceeds maximum supported limit")
        Double capital,

        @DecimalMin(value = "1.0", message = "riskAmount must be at least 1")
        @DecimalMax(value = "1000000000.0", message = "riskAmount exceeds maximum supported limit")
        Double riskAmount,

        @DecimalMin(value = "0.1", message = "riskPercentage must be at least 0.1%")
        @DecimalMax(value = "10.0", message = "riskPercentage must not exceed 10.0%")
        Double riskPercentage,

        String interval,

        @Min(value = 1, message = "limit must be at least 1")
        @Max(value = 5, message = "limit must not exceed 5")
        Integer limit,

        @Size(max = 30, message = "Custom symbols list cannot exceed 30 tickers")
        List<String> symbols
) {}

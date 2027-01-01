package com.stockanalyzer.intraday.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record IntradayAnalysisRequest(
        @NotBlank(message = "Stock symbol is required (e.g., RELIANCE.NS or SBIN.NS)")
        @Pattern(
                regexp = "^[A-Za-z0-9^._&-]{1,25}$",
                message = "Symbol contains invalid characters"
        )
        String symbol,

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

        String interval
) {}

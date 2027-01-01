package com.stockanalyzer.dto;

import com.stockanalyzer.model.TradeAction;

import java.util.List;

public record DecisionDto(
        TradeAction status,
        int confidenceScore,
        List<String> rationale
) {}

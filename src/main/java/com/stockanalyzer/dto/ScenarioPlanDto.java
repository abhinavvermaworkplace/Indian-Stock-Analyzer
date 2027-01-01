package com.stockanalyzer.dto;

import java.util.List;

public record ScenarioPlanDto(
        String upsideZone,
        String downsideZone,
        double supportLevel,
        double resistanceLevel,
        double pivotPoint,
        double invalidationLevel,
        List<String> riskFactors
) {}

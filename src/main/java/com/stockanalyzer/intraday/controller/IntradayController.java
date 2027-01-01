package com.stockanalyzer.intraday.controller;

import com.stockanalyzer.intraday.dto.IntradayAnalysisRequest;
import com.stockanalyzer.intraday.dto.IntradayAnalysisResponse;
import com.stockanalyzer.intraday.dto.IntradayPickRequest;
import com.stockanalyzer.intraday.dto.IntradayPicksResponse;
import com.stockanalyzer.intraday.service.IntradayAnalysisService;
import com.stockanalyzer.intraday.service.IntradayScreenerService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Isolated REST controller strictly for Intraday (MIS, same-day) analysis & screening.
 * Keeps intraday flow completely separate from Swing/Delivery endpoints.
 */
@RestController
@RequestMapping("/api/v1/intraday")
public class IntradayController {

    private final IntradayAnalysisService intradayAnalysisService;
    private final IntradayScreenerService intradayScreenerService;

    public IntradayController(
            IntradayAnalysisService intradayAnalysisService,
            IntradayScreenerService intradayScreenerService) {
        this.intradayAnalysisService = intradayAnalysisService;
        this.intradayScreenerService = intradayScreenerService;
    }

    @PostMapping(
            value = "/analyze",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<IntradayAnalysisResponse> analyzeIntraday(
            @Valid @RequestBody IntradayAnalysisRequest request) {
        return ResponseEntity.ok(intradayAnalysisService.analyze(request));
    }

    @PostMapping(
            value = "/top-picks",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<IntradayPicksResponse> getTopIntradayPicks(
            @Valid @RequestBody IntradayPickRequest request) {
        return ResponseEntity.ok(intradayScreenerService.findTopPicks(request));
    }
}

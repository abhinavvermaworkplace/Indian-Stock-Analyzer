package com.stockanalyzer.controller;

import com.stockanalyzer.dto.AnalysisRequest;
import com.stockanalyzer.service.StockAnalysisService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class StockAnalysisController {

    private final StockAnalysisService stockAnalysisService;

    public StockAnalysisController(StockAnalysisService stockAnalysisService) {
        this.stockAnalysisService = stockAnalysisService;
    }

    @PostMapping(
            value = "/analyze",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<?> analyzeStock(
            @Valid @RequestBody AnalysisRequest request,
            @RequestParam(name = "detail", defaultValue = "compact") String detail) {
        if ("full".equalsIgnoreCase(detail)) {
            return ResponseEntity.ok(stockAnalysisService.analyze(request));
        }
        return ResponseEntity.ok(stockAnalysisService.analyzeCompact(request));
    }

    @GetMapping(value = "/health", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "indian-stock-analyzer",
                "timestamp", Instant.now().toString()
        ));
    }
}

package com.stockanalyzer.controller;

import com.stockanalyzer.dto.SwingPickRequest;
import com.stockanalyzer.dto.SwingPicksResponse;
import com.stockanalyzer.service.SwingScreenerService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/swing")
public class SwingScreenerController {

    private final SwingScreenerService swingScreenerService;

    public SwingScreenerController(SwingScreenerService swingScreenerService) {
        this.swingScreenerService = swingScreenerService;
    }

    @PostMapping(
            value = "/top-picks",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SwingPicksResponse> getTopSwingPicks(@Valid @RequestBody SwingPickRequest request) {
        return ResponseEntity.ok(swingScreenerService.findTopPicks(request));
    }
}

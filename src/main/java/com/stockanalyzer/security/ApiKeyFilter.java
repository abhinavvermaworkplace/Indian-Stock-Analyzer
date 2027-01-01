package com.stockanalyzer.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;

/**
 * Optional API key guard for public cloud deployments (Render / Koyeb).
 * Disabled automatically when API_KEY env var is unset/blank so local Postman works friction-free.
 * Health endpoint (/api/v1/health) stays public for platform readiness probes.
 */
@Component
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-API-Key";

    private final String configuredApiKey;

    public ApiKeyFilter(@Value("${stock-analyzer.security.api-key:}") String configuredApiKey) {
        this.configuredApiKey = configuredApiKey != null ? configuredApiKey.trim() : "";
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (configuredApiKey.isEmpty()) {
            return true;
        }
        String path = request.getRequestURI();
        return "/api/v1/health".equals(path) || !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String provided = request.getHeader(HEADER_NAME);
        if (provided == null || !constantTimeEquals(configuredApiKey, provided.trim())) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            String body = String.format(
                    "{\"timestamp\":\"%s\",\"status\":401,\"error\":\"UNAUTHORIZED\","
                            + "\"message\":\"Missing or invalid %s header\",\"path\":\"%s\"}",
                    Instant.now(), HEADER_NAME, request.getRequestURI()
            );
            response.getWriter().write(body);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }
}

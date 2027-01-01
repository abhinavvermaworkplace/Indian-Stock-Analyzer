package com.stockanalyzer.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ApiKeyFilterTest {

    @Test
    void skipsFilterWhenApiKeyNotConfigured() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("");
        var req = new MockHttpServletRequest("POST", "/api/v1/analyze");

        assertThat(filter.shouldNotFilter(req)).isTrue();
    }

    @Test
    void allowsHealthEndpointWithoutApiKey() {
        ApiKeyFilter filter = new ApiKeyFilter("secret-123");
        var req = new MockHttpServletRequest("GET", "/api/v1/health");

        assertThat(filter.shouldNotFilter(req)).isTrue();
    }

    @Test
    void rejectsMissingOrWrongApiKeyWith401() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-123");
        var req = new MockHttpServletRequest("POST", "/api/v1/swing/top-picks");
        req.addHeader(ApiKeyFilter.HEADER_NAME, "wrong");
        var res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(res.getContentAsString()).contains("UNAUTHORIZED");
        verify(chain, never()).doFilter(req, res);
    }

    @Test
    void allowsMatchingApiKey() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-123");
        var req = new MockHttpServletRequest("POST", "/api/v1/intraday/top-picks");
        req.addHeader(ApiKeyFilter.HEADER_NAME, "secret-123");
        var res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(200);
        verify(chain).doFilter(req, res);
    }
}

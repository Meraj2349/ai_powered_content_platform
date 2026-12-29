package com.example.skillmateai.user.filters;

import com.example.skillmateai.user.utilities.CreateResponseUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class IpRateLimitFilterTest {

    private static final int LIMIT = 2;

    private static IpRateLimitFilter filter(int trustedProxies) {
        return new IpRateLimitFilter(new CreateResponseUtil(), new ObjectMapper(), LIMIT, LIMIT, trustedProxies);
    }

    private static int call(IpRateLimitFilter filter, String remoteAddress, String... forwardedFor) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/public/health-check");
        request.setRemoteAddr(remoteAddress);
        for (String value : forwardedFor) request.addHeader("X-Forwarded-For", value);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    void headerIsIgnoredWithoutATrustedProxy() throws Exception {
        IpRateLimitFilter filter = filter(0);
        assertThat(call(filter, "9.9.9.9", "1.1.1.1")).isEqualTo(200);
        assertThat(call(filter, "9.9.9.9", "2.2.2.2")).isEqualTo(200);
        assertThat(call(filter, "9.9.9.9", "3.3.3.3")).isEqualTo(429);
    }

    @Test
    void clientCannotEscapeTheLimitByAddingAddressesInFrontOfTheProxys() throws Exception {
        IpRateLimitFilter filter = filter(1);
        assertThat(call(filter, "10.0.0.1", "1.1.1.1, 9.9.9.9")).isEqualTo(200);
        assertThat(call(filter, "10.0.0.2", "2.2.2.2, 9.9.9.9")).isEqualTo(200);
        assertThat(call(filter, "10.0.0.3", "3.3.3.3", "9.9.9.9")).isEqualTo(429);
    }

    @Test
    void clientsBehindTheSameProxyHaveSeparateLimits() throws Exception {
        IpRateLimitFilter filter = filter(1);
        call(filter, "10.0.0.1", "9.9.9.9");
        call(filter, "10.0.0.1", "9.9.9.9");
        assertThat(call(filter, "10.0.0.1", "8.8.8.8")).isEqualTo(200);
    }

    @Test
    void fallsBackToTheConnectionWhenTheHeaderIsMissing() throws Exception {
        assertThat(call(filter(1), "10.0.0.1")).isEqualTo(200);
    }
}

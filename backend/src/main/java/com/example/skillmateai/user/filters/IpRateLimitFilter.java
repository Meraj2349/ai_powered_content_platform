package com.example.skillmateai.user.filters;

import com.example.skillmateai.user.utilities.CreateResponseUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Bucket4j;
import io.github.bucket4j.Refill;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class IpRateLimitFilter extends OncePerRequestFilter {

    private final CreateResponseUtil createResponseUtil;
    private final ObjectMapper objectMapper;
    private final int requestsPerMinute;
    private final int authRequestsPerMinute; // stricter: these endpoints check passwords and one-time codes
    private final int trustedProxies;

    private final ConcurrentHashMap<String, Bucket> ipBuckets = new ConcurrentHashMap<>();

    public IpRateLimitFilter(CreateResponseUtil createResponseUtil,
                             ObjectMapper objectMapper,
                             @Value("${app.rate-limit.requests-per-minute:120}") int requestsPerMinute,
                             @Value("${app.rate-limit.auth-requests-per-minute:30}") int authRequestsPerMinute,
                             @Value("${app.rate-limit.trusted-proxies:0}") int trustedProxies) {
        this.createResponseUtil = createResponseUtil;
        this.objectMapper = objectMapper;
        this.requestsPerMinute = requestsPerMinute;
        this.authRequestsPerMinute = authRequestsPerMinute;
        this.trustedProxies = trustedProxies;
    }

    private Bucket createNewBucket(int limitPerMinute) {
        Bandwidth limit = Bandwidth.classic(limitPerMinute, Refill.intervally(limitPerMinute, Duration.ofMinutes(1)));
        return Bucket4j.builder().addLimit(limit).build();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();

        if (path.startsWith("/api/")) {
            String ip = getClientIP(request);
            boolean isAuth = path.startsWith("/api/v1/auth/");
            Bucket bucket = ipBuckets.computeIfAbsent((isAuth ? "auth:" : "api:") + ip,
                    k -> createNewBucket(isAuth ? authRequestsPerMinute : requestsPerMinute));

            if (bucket.tryConsume(1)) {
                filterChain.doFilter(request, response);
            } else {
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType("application/json");

                Map<String, Object> errorBody = createResponseUtil.createResponseBody(false, "Too many requests from your IP. Try again later");
                response.getWriter().write(objectMapper.writeValueAsString(errorBody));

            }
        } else {
            filterChain.doFilter(request, response);
        }
    }

    /**
     * Each proxy appends the address it saw, so only the last entries, one per trusted proxy, can be
     * believed. Everything before them is whatever the client chose to send.
     */
    private String getClientIP(HttpServletRequest request) {
        List<String> addresses = Collections.list(request.getHeaders("X-Forwarded-For")).stream()
                .flatMap(header -> Arrays.stream(header.split(",")))
                .map(String::trim)
                .toList();
        if (trustedProxies == 0 || addresses.size() < trustedProxies) {
            return request.getRemoteAddr();
        }
        return addresses.get(addresses.size() - trustedProxies);
    }
}

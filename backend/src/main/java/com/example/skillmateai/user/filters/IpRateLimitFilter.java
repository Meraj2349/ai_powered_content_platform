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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class IpRateLimitFilter extends OncePerRequestFilter {

    @Autowired
    private CreateResponseUtil createResponseUtil;

    @Autowired
    private ObjectMapper objectMapper;

    private final ConcurrentHashMap<String, Bucket> ipBuckets = new ConcurrentHashMap<>();

    @Value("${app.rate-limit.requests-per-minute:120}")
    private int requestsPerMinute;

    // Stricter, since these endpoints check passwords and one-time codes
    @Value("${app.rate-limit.auth-requests-per-minute:30}")
    private int authRequestsPerMinute;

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

    private String getClientIP(HttpServletRequest request) {
        String xfHeader = request.getHeader("X-Forwarded-For");
        return (xfHeader != null) ? xfHeader.split(",")[0] : request.getRemoteAddr();
    }
}
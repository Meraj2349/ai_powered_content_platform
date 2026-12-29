package com.example.skillmateai.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** The course worker proves itself with a shared key instead of a user's login. */
@Configuration
public class WorkerSecurityConfig {

    private final byte[] key;

    public WorkerSecurityConfig(@Value("${aiAnalyzer.apiKey:}") String key, Environment environment) {
        if (key.isBlank() && environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException("ANALYZER_API_KEY must be set in production");
        }
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }

    @Bean
    @Order(1)
    public SecurityFilterChain workerSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/internal/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(request -> request.anyRequest().access((authentication, context) ->
                        new AuthorizationDecision(isKey(context.getRequest().getHeader("X-API-Key")))))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) -> response.setStatus(401))
                        .accessDeniedHandler((request, response, ex) -> response.setStatus(401)))
                .build();
    }

    private boolean isKey(String provided) {
        // Without a configured key nobody gets in, rather than everybody
        return key.length > 0 && provided != null
                && MessageDigest.isEqual(key, provided.getBytes(StandardCharsets.UTF_8));
    }
}

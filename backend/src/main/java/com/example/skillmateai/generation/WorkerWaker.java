package com.example.skillmateai.generation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Hosting plans put an idle worker to sleep until it receives a request, and a sleeping worker doesn't
 * ask for jobs. The answer doesn't matter: the job is already saved.
 */
@Component
public class WorkerWaker {

    private final RestClient client;

    WorkerWaker(@Value("${aiAnalyzer.baseUrl}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(60_000);
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    void wake() {
        Thread.startVirtualThread(() -> {
            try {
                client.get().uri("/api/v1/health").retrieve().toBodilessEntity();
            } catch (RestClientException e) {
                // It will find the job by itself once it is running
            }
        });
    }
}

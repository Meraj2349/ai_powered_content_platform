package com.example.skillmateai.generation;

import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.user.services.VerificationEmailService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Generation from both sides: the learner's requests and the worker's. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GenerationApiTest {

    private static final String COURSE = "/api/v1/content/course-path";
    private static final String WORKER = "/internal/generation";
    private static final String KEY = "test-analyzer-key";

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MongoTemplate mongo;
    @Autowired UserRepository users;
    @Autowired MutableClock clock;
    @Autowired GenerationService generation;
    @MockitoBean VerificationEmailService emails;
    @MockitoBean WorkerWaker waker;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        mongo.getCollectionNames().forEach(name -> mongo.remove(new Query(), name));
        token = verifiedUser("ada@example.com");
    }

    private JsonNode send(MockHttpServletRequestBuilder request, Object body, int status) throws Exception {
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        String answer = mvc.perform(request).andExpect(status().is(status)).andReturn().getResponse().getContentAsString();
        return answer.isEmpty() ? json.nullNode() : json.readTree(answer);
    }

    private String verifiedUser(String email) throws Exception {
        String jwt = send(post("/api/v1/auth/signup"),
                Map.of("email", email, "password", "password123", "firstName", "Ada"), 200).get("jwt").asText();
        UserEntity user = users.findByEmail(email).orElseThrow();
        user.setVerified(true);
        users.save(user);
        return jwt;
    }

    private JsonNode generate(String jwt, String key, int status) throws Exception {
        MockHttpServletRequestBuilder request = post(COURSE + "/generate").header("Authorization", "Bearer " + jwt);
        if (key != null) request.header("Idempotency-Key", key);
        return send(request, Map.of("subject", " Python ", "difficulty", "Beginner"), status);
    }

    private String start() throws Exception {
        return generate(token, null, 202).get("requestId").asText();
    }

    private JsonNode job(String id) throws Exception {
        return send(get(COURSE + "/generate/status/" + id).header("Authorization", "Bearer " + token), null, 200).get("job");
    }

    private JsonNode work(String path, Object body, int status) throws Exception {
        return send(post(WORKER + "/" + path).header("X-API-Key", KEY), body, status);
    }

    private ObjectNode example(String name) throws Exception {
        return (ObjectNode) json.readTree(Files.readString(Path.of("../contracts/generation", name + ".json")));
    }

    private void saveTopics(String id, int attempt, int withVideo, int without) throws Exception {
        work(id + "/plan", Map.of("attempt", attempt, "topics",
                IntStream.range(0, withVideo + without).mapToObj(i -> "Topic " + i).toList()), 204);
        for (int i = 0; i < withVideo + without; i++) {
            work(id + "/topics/" + i, example(i < withVideo ? "topic-with-video" : "topic-without-video"), 204);
        }
    }

    @Test
    void workerEndpointsNeedTheSharedKey() throws Exception {
        send(post(WORKER + "/claim"), null, 401);
        send(post(WORKER + "/claim").header("X-API-Key", "wrong"), null, 401);
        send(post(WORKER + "/claim").header("Authorization", "Bearer " + token), null, 401);
        send(get(WORKER + "/anything"), null, 401);
        work("claim", null, 204);
    }

    @Test
    void theWholeGenerationUsesTheAgreedMessages() throws Exception {
        String id = start();
        verify(waker).wake();
        assertThat(job(id).get("status").asText()).isEqualTo("PENDING");

        assertThat(work("claim", null, 200)).isEqualTo(example("claimed-new").put("jobId", id));
        work(id + "/plan", example("plan"), 204);
        work(id + "/topics/0", example("topic-with-video"), 204);
        work(id + "/renew", example("renew"), 204);
        JsonNode running = job(id);
        assertThat(running.get("status").asText()).isEqualTo("RUNNING");
        assertThat(running.get("completedTopics").asInt()).isEqualTo(1);
        assertThat(running.get("totalTopics").asInt()).isEqualTo(2);
        work(id + "/complete", example("complete"), 409); // a topic is missing

        clock.advance(Duration.ofMinutes(3));
        assertThat(work("claim", null, 200)).isEqualTo(example("claimed-resumed").put("jobId", id));
        work(id + "/topics/1", example("topic-with-video"), 409); // from the first attempt
        work(id + "/topics/1", example("topic-with-video").put("attempt", 2), 204);
        work(id + "/complete", example("complete").put("attempt", 2), 204);
        work(id + "/complete", example("complete").put("attempt", 2), 204); // the answer may get lost

        JsonNode done = job(id);
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        JsonNode course = send(get(COURSE + "/" + done.get("coursePathId").asText())
                .header("Authorization", "Bearer " + token), null, 200);
        assertThat(course.get("topics").findValuesAsText("name")).containsExactly("Variables", "Loops");
    }

    @Test
    void waitingForQuotaIsShownAndEnds() throws Exception {
        String id = start();
        work("claim", null, 200);
        work(id + "/postpone", example("postpone"), 204);
        assertThat(job(id).get("status").asText()).isEqualTo("PENDING");
        assertThat(job(id).get("waitingUntil").asLong()).isEqualTo(clock.instant().plus(Duration.ofHours(8)).toEpochMilli());
        work("claim", null, 204);
        clock.advance(Duration.ofHours(8));
        work("claim", null, 200);
        assertThat(job(id).get("waitingUntil").isNull()).isTrue();
    }

    @Test
    void failuresAreRetriedOrShownWithoutDetails() throws Exception {
        String id = start();
        work("claim", null, 200);
        work(id + "/fail", example("fail"), 204);
        assertThat(job(id).get("status").asText()).isEqualTo("PENDING");
        clock.advance(Duration.ofMinutes(2));
        work("claim", null, 200);
        work(id + "/fail", example("fail").put("attempt", 2).put("temporary", false), 204);
        assertThat(job(id).get("status").asText()).isEqualTo("FAILED");
        assertThat(job(id).get("error").asText()).isNotBlank();
    }

    @Test
    void aFewMissingVideosAreReportedButManyFailTheCourse() throws Exception {
        String good = start();
        work("claim", null, 200);
        saveTopics(good, 1, 7, 3);
        work(good + "/complete", example("complete"), 204);
        assertThat(job(good).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(job(good).get("skippedTopics")).hasSize(3);
        assertThat(job(good).get("skippedTopics").get(0).asText()).isEqualTo("Topic 7");

        String poor = start();
        work("claim", null, 200);
        saveTopics(poor, 1, 6, 4);
        work(poor + "/complete", example("complete"), 204);
        assertThat(job(poor).get("status").asText()).isEqualTo("FAILED");
        assertThat(mongo.getCollection("content_coursePath").countDocuments()).isEqualTo(1);
    }

    @Test
    void repeatedClicksStartOneCourse() throws Exception {
        String first = generate(token, "click-1", 202).get("requestId").asText();
        assertThat(generate(token, "click-1", 202).get("requestId").asText()).isEqualTo(first);
        String other = verifiedUser("eve@example.com");
        assertThat(generate(other, "click-1", 202).get("requestId").asText()).isNotEqualTo(first);
        send(get(COURSE + "/generate/status/" + first).header("Authorization", "Bearer " + other), null, 404);
    }

    @Test
    void oneCourseAtATimeAndTwoADay() throws Exception {
        for (int i = 0; i < 2; i++) {
            String id = start();
            assertThat(generate(token, null, 409).get("message").asText()).contains("already");
            work("claim", null, 200);
            saveTopics(id, 1, 1, 0);
            work(id + "/complete", example("complete"), 204);
        }
        assertThat(generate(token, null, 429).get("message").asText()).contains("2 courses");
        clock.advance(Duration.ofHours(25));
        start();
    }

    @Test
    void invalidWorkerMessagesAreRejected() throws Exception {
        String id = start();
        work("claim", null, 200);
        for (Object topics : List.of(List.of(), List.of(" "), List.of("x".repeat(301)), IntStream.range(0, 51).mapToObj(i -> "T").toList())) {
            work(id + "/plan", Map.of("attempt", 1, "topics", topics), 400);
        }
        work(id + "/plan", example("plan"), 204);
        work(id + "/topics/0", example("topic-with-video").put("videoId", "javascript:x"), 400);
        work(id + "/topics/7", example("topic-with-video"), 409);
        work(id + "/postpone", example("postpone").put("until", "2027-01-01T00:00:00Z"), 400);
        work("missing/renew", example("renew"), 409);
    }

    @Test
    void deletingTheAccountStopsItsGeneration() throws Exception {
        String id = start();
        work("claim", null, 200);
        send(delete("/api/v1/user/delete").header("Authorization", "Bearer " + token), null, 200);
        work(id + "/plan", example("plan"), 409);
        assertThat(mongo.getCollection("content_generationJob").countDocuments()).isZero();
    }

    @Test
    void theWorkerIsWokenOnlyWhenWorkIsWaiting() throws Exception {
        clearInvocations(waker);
        generation.wakeWorkerIfNeeded();
        verifyNoInteractions(waker);
        start();
        clearInvocations(waker);
        generation.wakeWorkerIfNeeded();
        verify(waker).wake();
    }
}

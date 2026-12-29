package com.example.skillmateai.generation;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.video.Videos;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Generation from both sides: the learner's requests and the worker's. */
class GenerationApiTest extends ApiTest {

    private static final String WORKER = "/internal/generation";

    @Autowired GenerationService generation;
    @Autowired Videos videos;

    /** Sends a message to the generation endpoints. */
    @Override
    protected JsonNode work(String path, Object body, int status) throws Exception {
        return super.work("generation/" + path, body, status);
    }

    @Override
    protected ObjectNode example(String name) throws Exception {
        return super.example("generation/" + name);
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

    private JsonNode approve(String jwt, String id, Object topics, int status) throws Exception {
        return send(put(COURSE + "/generate/" + id + "/topics").header("Authorization", "Bearer " + jwt), Map.of("topics", topics), status);
    }

    private JsonNode cancel(String jwt, String id, int status) throws Exception {
        return send(delete(COURSE + "/generate/" + id).header("Authorization", "Bearer " + jwt), null, status);
    }

    private JsonNode current(String jwt) throws Exception {
        return send(get(COURSE + "/generate/current").header("Authorization", "Bearer " + jwt), null, 200).get("job");
    }

    /** Starts a course and has its topics planned. */
    private String startAndPlan(String... topics) throws Exception {
        String id = start();
        work("claim", null, 200);
        work(id + "/plan", Map.of("attempt", 1, "topics", topics), 204);
        return id;
    }

    /** Generates a course up to its last step, which attempt 2 has to do. */
    private String startAndFindVideos(int withVideo, int without) throws Exception {
        String[] topics = IntStream.range(0, withVideo + without).mapToObj(i -> "Topic " + i).toArray(String[]::new);
        String id = startAndPlan(topics);
        approve(token, id, topics, 200);
        work("claim", null, 200);
        for (int i = 0; i < topics.length; i++) {
            work(id + "/topics/" + i, example(i < withVideo ? "topic-with-video" : "topic-without-video"), 204);
        }
        return id;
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
        work(id + "/renew", example("renew"), 204);
        work(id + "/plan", example("plan"), 204);
        work(id + "/plan", example("plan"), 204); // the answer may get lost
        assertThat(job(id).get("status").asText()).isEqualTo("REVIEW");
        assertThat(texts(job(id).get("topics"))).containsExactly("Variables", "Loops");
        assertThat(job(id).get("maxTopics").asInt()).isEqualTo(15);
        work("claim", null, 204);
        clearInvocations(waker);
        approve(token, id, List.of("Variables", "Loops"), 200);
        verify(waker).wake();

        assertThat(work("claim", null, 200)).isEqualTo(example("claimed-approved").put("jobId", id));
        work(id + "/topics/0", example("topic-with-video"), 204);
        JsonNode running = job(id);
        assertThat(running.get("status").asText()).isEqualTo("RUNNING");
        assertThat(running.get("completedTopics").asInt()).isEqualTo(1);
        assertThat(running.get("totalTopics").asInt()).isEqualTo(2);
        work(id + "/complete", example("complete"), 409); // a topic is missing

        clock.advance(Duration.ofMinutes(3));
        assertThat(work("claim", null, 200)).isEqualTo(example("claimed-resumed").put("jobId", id));
        work(id + "/topics/1", example("topic-with-video"), 409); // from an earlier attempt
        work(id + "/topics/1", example("topic-with-video").put("attempt", 3), 204);
        work(id + "/complete", example("complete").put("attempt", 3), 204);
        work(id + "/complete", example("complete").put("attempt", 3), 204); // the answer may get lost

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
        String good = startAndFindVideos(7, 3);
        work(good + "/complete", example("complete"), 204);
        assertThat(job(good).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(job(good).get("skippedTopics")).hasSize(3);
        assertThat(job(good).get("skippedTopics").get(0).asText()).isEqualTo("Topic 7");

        String poor = startAndFindVideos(6, 4);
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
            String id = startAndFindVideos(1, 0);
            assertThat(generate(token, null, 409).get("message").asText()).contains("already");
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
        approve(token, id, List.of("Variables", "Loops"), 200);
        work("claim", null, 200);
        work(id + "/topics/0", example("topic-with-video").put("videoId", "javascript:x"), 400);
        for (List<String> others : List.of(List.of("bad"), List.of("bbbbbbbbbbb", "ccccccccccc", "ddddddddddd", "eeeeeeeeeee", "fffffffffff"))) {
            work(id + "/topics/0", example("topic-with-video").set("alternativeVideoIds", json.valueToTree(others)), 400);
        }
        work(id + "/topics/0", example("topic-with-video").without(List.of("alternativeVideoIds")), 204); // an older worker
        work(id + "/topics/7", example("topic-with-video"), 409);
        work(id + "/postpone", example("postpone").put("attempt", 2).put("until", "2027-01-01T00:00:00Z"), 400);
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

    @Test
    void theWorkerIsWokenToCheckVideos() {
        videos.registerUnchecked(List.of("aaaaaaaaaaa"));
        generation.wakeWorkerIfNeeded();
        verify(waker).wake();
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(element -> texts.add(element.asText()));
        return texts;
    }

    @Test
    void theLearnersChangesAreWhatGetsSearched() throws Exception {
        String id = startAndPlan("Variables", "Loops", "Files");
        approve(token, id, List.of(" Files ", "Classes"), 200);
        assertThat(texts(work("claim", null, 200).get("topics"))).containsExactly("Files", "Classes");
        approve(token, id, List.of("Other"), 200); // a second click changes nothing
        assertThat(texts(job(id).get("topics"))).containsExactly("Files", "Classes");
    }

    @Test
    void unusableTopicListsAreRefused() throws Exception {
        String id = startAndPlan("Variables", "Loops");
        for (List<String> topics : List.of(List.<String>of(), List.of(" "), List.of("x".repeat(301)),
                List.of("For loops", "for-Loops!"), IntStream.range(0, 16).mapToObj(i -> "T" + i).toList())) {
            assertThat(approve(token, id, topics, 400).get("message").asText()).isNotBlank();
        }
        assertThat(job(id).get("status").asText()).isEqualTo("REVIEW");
        approve(token, id, List.of("C", "C++", "C#", "দিন", "দান"), 200);
    }

    @Test
    void aPlanCanBeCancelledButNotApprovedAfterwards() throws Exception {
        String id = startAndPlan("Variables");
        cancel(token, id, 200);
        cancel(token, id, 200);
        approve(token, id, List.of("Variables"), 409);
        assertThat(job(id).get("status").asText()).isEqualTo("CANCELLED");

        String next = startAndPlan("Variables");
        approve(token, next, List.of("Variables"), 200);
        cancel(token, next, 409);
    }

    @Test
    void anotherDeviceFindsTheWaitingPlan() throws Exception {
        assertThat(current(token).isNull()).isTrue();
        String id = startAndPlan("Variables");
        assertThat(current(token).get("id").asText()).isEqualTo(id);
        assertThat(generate(token, null, 409).get("message").asText()).contains("already");
        cancel(token, id, 200);
        assertThat(current(token).isNull()).isTrue();
    }

    @Test
    void plansOfOthersCannotBeSeenOrChanged() throws Exception {
        String id = startAndPlan("Variables");
        String other = verifiedUser("eve@example.com");
        approve(other, id, List.of("Hacking"), 404);
        cancel(other, id, 404);
        assertThat(current(other).isNull()).isTrue();
        assertThat(job(id).get("status").asText()).isEqualTo("REVIEW");
    }

    @Test
    void cancelledPlansDoNotUseUpCoursesButAreLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            cancel(token, startAndPlan("Variables"), 200);
        }
        assertThat(generate(token, null, 429).get("message").asText()).contains("10");
        clock.advance(Duration.ofHours(25));
        start();
    }
}

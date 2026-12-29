package com.example.skillmateai.content;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.content.services.CourseVideos;
import com.example.skillmateai.video.Videos;
import com.example.skillmateai.video.domain.Video;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Topics whose videos are all gone get a new one. */
class VideoRepairTest extends ApiTest {

    private static final String A = "aaaaaaaaaaa", B = "bbbbbbbbbbb", C = "ccccccccccc";

    @Autowired CourseVideos courseVideos;
    @Autowired Videos videos;

    private void topic(String id, String name, String video, String... alternatives) {
        mongo.save(TopicEntity.builder().id(id).name(name).description("Old").alternativeVideoIds(List.of(alternatives))
                .videoInfo(VideoInfo.builder().youtubeUrl("https://www.youtube.com/watch?v=" + video).startTime(30).build()).build());
    }

    private void course(String... topics) {
        mongo.save(CoursePathEntity.builder().id("c1").title("Python Learning Path").targetLevel("beginner").topics(List.of(topics)).build());
    }

    private void gone(String... ids) {
        for (String id : ids) mongo.save(Video.builder().id(id).available(false).checkAfter(Long.MAX_VALUE).build());
    }

    private JsonNode shown() throws Exception {
        return send(get(COURSE + "/c1").header("Authorization", "Bearer " + token), null, 200).at("/topics/0");
    }

    private JsonNode claim(int status) throws Exception {
        return work("videos/repairs/claim", null, status);
    }

    private void brokenTopic() {
        topic("t1", "Loops", A);
        course("t1");
        gone(A);
        courseVideos.sweep();
    }

    @Test
    void aTopicWithoutAWorkingVideoGetsANewOneAndKeepsTheProgress() throws Exception {
        topic("t1", "Loops", A);
        course("t1");
        JsonNode enrolled = send(post(COURSE + "/enroll").header("Authorization", "Bearer " + token), Map.of("coursePathId", "c1"), 200);
        send(post(COURSE + "/progress/toggle-topic-status").header("Authorization", "Bearer " + token),
                Map.of("progressId", enrolled.at("/data/progressId").asText(), "topicId", "t1"), 200);
        gone(A);
        courseVideos.sweep();

        assertThat(claim(200)).isEqualTo(example("videos/claimed-repair"));
        work("videos/repairs/t1", example("videos/repair"), 204);
        work("videos/repairs/t1", example("videos/repair"), 204); // the answer may get lost

        assertThat(shown().get("videoId").asText()).isEqualTo(B);
        assertThat(shown().get("videoIds")).hasSize(2);
        assertThat(shown().get("videoReason").asText()).isEqualTo("Clear explanation");
        assertThat(shown().get("description").isNull()).isTrue(); // described the old video
        assertThat(shown().at("/videoInfo/startTime").isMissingNode() || shown().at("/videoInfo/startTime").isNull()).isTrue();
        JsonNode progress = send(get(COURSE + "/progress/c1").header("Authorization", "Bearer " + token), null, 200).get("progress");
        assertThat(progress.at("/progress/0/covered").asBoolean()).isTrue();
        clock.advance(Duration.ofDays(7));
        assertThat(videos.claimDue()).containsExactlyInAnyOrder(B, C);
        claim(204);
    }

    @Test
    void aWorkingAlternativeNeedsNoSearch() throws Exception {
        topic("t1", "Loops", A, B);
        course("t1");
        gone(A);
        courseVideos.sweep();
        claim(204);
        assertThat(shown().get("videoId").asText()).isEqualTo(B);
    }

    @Test
    void nothingFoundIsTriedAgainAfter30Days() throws Exception {
        brokenTopic();
        claim(200);
        work("videos/repairs/t1", example("videos/repair-nothing-found"), 204);
        assertThat(shown().get("videoId").isNull()).isTrue();
        clock.advance(Duration.ofDays(29));
        courseVideos.sweep();
        claim(204);
        clock.advance(Duration.ofDays(1));
        claim(200);
    }

    @Test
    void aStoppedWorkersRepairIsHandedOutAgain() throws Exception {
        brokenTopic();
        claim(200);
        claim(204);
        clock.advance(Duration.ofMinutes(10));
        claim(200);
    }

    @Test
    void repairsThatAreNoLongerNeededAreDropped() throws Exception {
        brokenTopic();
        mongo.save(Video.builder().id(A).available(true).build());
        claim(204);
        gone(A);
        courseVideos.sweep();
        mongo.remove(CoursePathEntity.builder().id("c1").build());
        claim(204);
        assertThat(mongo.getCollection("content_videoRepair").countDocuments()).isZero();
    }

    @Test
    void atMostTenRepairsADayEvenWithSeveralWorkers() throws Exception {
        String[] ids = IntStream.range(0, 12).mapToObj(i -> "t" + i).toArray(String[]::new);
        for (String id : ids) topic(id, "Topic " + id, A);
        course(ids);
        gone(A);
        courseVideos.sweep();

        List<String> claimed = new ArrayList<>();
        Callable<JsonNode> claim = () -> json.readTree(mvc.perform(post("/internal/videos/repairs/claim").header("X-API-Key", KEY))
                .andReturn().getResponse().getContentAsString() + " ");
        try (var pool = Executors.newFixedThreadPool(3)) {
            for (var answer : pool.invokeAll(Collections.nCopies(14, claim))) {
                if (answer.get().has("topicId")) claimed.add(answer.get().get("topicId").asText());
            }
        }
        assertThat(claimed).hasSize(10).doesNotHaveDuplicates();
        clock.advance(Duration.ofHours(24));
        claim(200);
    }

    @Test
    void invalidResultsAreRejected() throws Exception {
        brokenTopic();
        claim(200);
        work("videos/repairs/t1", example("videos/repair").put("videoId", "bad"), 400);
        work("videos/repairs/t1", example("videos/repair").put("reason", "x".repeat(301)), 400);
        assertThat(shown().get("videoId").isNull()).isTrue();
    }
}

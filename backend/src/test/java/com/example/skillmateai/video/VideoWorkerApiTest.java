package com.example.skillmateai.video;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.content.services.CourseVideos;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** What the worker asks about videos. */
class VideoWorkerApiTest extends ApiTest {

    @Autowired VideoSearches searches;
    @Autowired Videos videos;
    @Autowired CourseVideos courseVideos;

    private JsonNode saved(String query) throws Exception {
        return send(get("/internal/videos/searches").param("query", query).header("X-API-Key", KEY), null, 200);
    }

    @Test
    void anEarlierSearchIsFoundAgainIgnoringCaseAndSpacing() throws Exception {
        assertThat(saved("Python Loops")).isEqualTo(example("videos/no-saved-search"));
        work("videos/searches", example("videos/save-search"), 204);
        assertThat(saved("Python Loops")).isEqualTo(example("videos/saved-search"));
        assertThat(saved(" python   LOOPS ")).isEqualTo(example("videos/saved-search"));
        assertThat(saved("Python")).isEqualTo(example("videos/no-saved-search"));
    }

    @Test
    void aSearchIsForgottenAfter29Days() throws Exception {
        work("videos/searches", example("videos/save-search"), 204);
        clock.advance(Duration.ofDays(29).minusSeconds(1));
        searches.deleteExpired();
        assertThat(saved("Python Loops").get("videoIds")).hasSize(2);
        clock.advance(Duration.ofSeconds(1));
        assertThat(saved("Python Loops").get("videoIds")).isEmpty();
        assertThat(mongo.getCollection("content_videoSearch").countDocuments()).isEqualTo(1);
        searches.deleteExpired();
        assertThat(mongo.getCollection("content_videoSearch").countDocuments()).isZero();
    }

    @Test
    void aNewerSearchReplacesTheOldOne() throws Exception {
        work("videos/searches", example("videos/save-search"), 204);
        clock.advance(Duration.ofDays(20));
        work("videos/searches", Map.of("query", "python loops", "videoIds", List.of("ccccccccccc")), 204);
        clock.advance(Duration.ofDays(20));
        assertThat(saved("Python Loops").get("videoIds").get(0).asText()).isEqualTo("ccccccccccc");
    }

    @Test
    void invalidSearchesAreRejected() throws Exception {
        send(get("/internal/videos/searches").param("query", "x"), null, 401);
        for (List<String> ids : List.of(List.<String>of(), List.of("javascript:x"),
                IntStream.range(0, 51).mapToObj("video%06d"::formatted).toList())) {
            work("videos/searches", Map.of("query", "x", "videoIds", ids), 400);
        }
        work("videos/searches", Map.of("query", " ", "videoIds", List.of("aaaaaaaaaaa")), 400);
        work("videos/searches", Map.of("query", "x".repeat(601), "videoIds", List.of("aaaaaaaaaaa")), 400);
    }

    @Test
    void videosAreCheckedWithTheAgreedMessages() throws Exception {
        work("videos/checks/claim", null, 204);
        videos.registerUnchecked(List.of("aaaaaaaaaaa", "bbbbbbbbbbb"));
        for (int day = 0; day < 2; day++) {
            JsonNode claimed = work("videos/checks/claim", null, 200);
            assertThat(claimed.get("videoIds")).containsExactlyInAnyOrderElementsOf(example("videos/claimed-checks").get("videoIds"));
            work("videos/checks", example("videos/checked"), 204);
            clock.advance(Duration.ofDays(7));
        }
        assertThat(videos.unavailable(List.of("aaaaaaaaaaa", "bbbbbbbbbbb"))).containsExactly("bbbbbbbbbbb");
        work("videos/checks", Map.of("checked", List.of("aaaaaaaaaaa")), 400);
    }

    @Test
    void videosOfExistingCoursesAreRegistered() throws Exception {
        mongo.save(TopicEntity.builder().id("t1").alternativeVideoIds(List.of("bbbbbbbbbbb"))
                .videoInfo(VideoInfo.builder().youtubeUrl("https://youtu.be/aaaaaaaaaaa").build()).build());
        mongo.save(TopicEntity.builder().id("t2").build());
        courseVideos.register();
        assertThat(work("videos/checks/claim", null, 200).get("videoIds")).hasSize(2);
    }
}

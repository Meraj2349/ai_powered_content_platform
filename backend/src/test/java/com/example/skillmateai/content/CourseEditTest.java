package com.example.skillmateai.content;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.ReviewEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.content.repositories.CoursePathRepository;
import com.example.skillmateai.video.Videos;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Ada edits her course, in which she is enrolled. */
class CourseEditTest extends ApiTest {

    private static final String A = "aaaaaaaaaaa", B = "bbbbbbbbbbb", LINK = "https://youtu.be/" + B;

    @Autowired Videos videos;
    @Autowired CoursePathRepository courses;

    @BeforeEach
    void saveCourse() throws Exception {
        List<String> ids = List.of("t1", "t2", "t3");
        for (String id : ids) {
            mongo.save(TopicEntity.builder().id(id).name("Topic " + id).videoInfo(VideoInfo.of(A)).videoReason("Clear")
                    .prerequisites(id.equals("t3") ? List.of("t2") : List.of()).build());
        }
        mongo.save(CoursePathEntity.builder().id("c1").subject("Python").title("Python Learning Path").targetLevel("beginner")
                .creatorId(userId("ada@example.com")).published(false).topics(ids).build());
        as(token, post(COURSE + "/enroll"), Map.of("coursePathId", "c1"), 200);
    }

    private static Map<String, String> kept(String id) {
        return Map.of("id", id, "name", "Topic " + id);
    }

    private static Map<String, String> added(String name) {
        return Map.of("name", name);
    }

    private static Map<String, String> added(String name, String link) {
        return Map.of("name", name, "videoUrl", link);
    }

    @SafeVarargs
    private JsonNode edit(int revision, int status, Map<String, String>... topics) throws Exception {
        return edit(token, "My course", revision, status, List.of(topics));
    }

    private JsonNode edit(String jwt, String title, int revision, int status, List<Map<String, String>> topics) throws Exception {
        return as(jwt, put(COURSE + "/c1/outline"), Map.of("title", title, "revision", revision, "topics", topics), status);
    }

    private JsonNode shown() throws Exception {
        return as(token, get(COURSE + "/c1"), null, 200);
    }

    private List<String> names() throws Exception {
        return shown().get("topics").findValuesAsText("name");
    }

    private JsonNode progress() throws Exception {
        return as(token, get(COURSE + "/progress/c1"), null, 200).get("progress");
    }

    private void finish(String topicId) throws Exception {
        as(token, post(COURSE + "/progress/toggle-topic-status"), Map.of("progressId", progress().get("id").asText(), "topicId", topicId), 200);
    }

    private Map<String, Boolean> covered() throws Exception {
        Map<String, Boolean> covered = new HashMap<>();
        progress().get("progress").forEach(entry -> covered.put(entry.get("topicId").asText(), entry.get("covered").asBoolean()));
        return covered;
    }

    @Test
    void titleNamesAndOrderCanBeChanged() throws Exception {
        assertThat(shown().at("/coursePath/revision").asInt()).isZero();
        edit(0, 200, kept("t3"), Map.of("id", "t1", "name", " Basics "), kept("t2"));
        assertThat(names()).containsExactly("Topic t3", "Basics", "Topic t2");
        assertThat(shown().at("/coursePath/title").asText()).isEqualTo("My course");
        assertThat(shown().at("/coursePath/revision").asInt()).isEqualTo(1);
        assertThat(shown().at("/topics/1/videoId").asText()).isEqualTo(A);
    }

    @Test
    void progressFollowsTheCourse() throws Exception {
        finish("t1");
        finish("t2");
        assertThat(progress().get("readiness").asInt()).isEqualTo(66);
        edit(0, 200, kept("t1"), added("New", LINK), kept("t3"), added("Newer", LINK));
        String added = shown().at("/topics/1/id").asText();
        assertThat(covered()).hasSize(4).containsEntry("t1", true).containsEntry("t3", false).containsEntry(added, false);
        assertThat(progress().get("readiness").asInt()).isEqualTo(25);
        finish(added);
        assertThat(progress().get("readiness").asInt()).isEqualTo(50);
    }

    @Test
    void removedTopicsAreDeletedWithEverythingThatNamesThem() throws Exception {
        edit(0, 200, kept("t1"), kept("t3"));
        assertThat(mongo.findAll(TopicEntity.class)).extracting(TopicEntity::getId).containsExactly("t1", "t3");
        assertThat(shown().at("/topics/1/prerequisites")).isEmpty();
    }

    @Test
    void aLinkedVideoIsShownAndWatched() throws Exception {
        edit(0, 200, kept("t1"), added("New", " www.youtube.com/watch?v=" + B + "&t=3s "));
        assertThat(shown().at("/topics/1/videoId").asText()).isEqualTo(B);
        assertThat(shown().at("/topics/1/searching").asBoolean()).isFalse();
        assertThat(videos.claimDue()).contains(B);
    }

    @Test
    void aVideoIsSearchedForATopicWithoutALink() throws Exception {
        edit(0, 200, kept("t1"), added("Decorators"));
        assertThat(shown().at("/topics/1/videoId").isNull()).isTrue();
        assertThat(shown().at("/topics/1/searching").asBoolean()).isTrue();

        JsonNode task = work("videos/repairs/claim", null, 200);
        assertThat(task.get("topic").asText()).isEqualTo("Decorators");
        assertThat(task.get("subject").asText()).isEqualTo("Python");
        assertThat(task.get("excludedVideoIds")).isEmpty();
        assertThat(shown().at("/topics/1/searching").asBoolean()).isTrue();
        String id = task.get("topicId").asText();
        work("videos/repairs/" + id, example("videos/repair-nothing-found"), 204);
        assertThat(shown().at("/topics/1/searching").asBoolean()).isFalse();
        work("videos/repairs/" + id, example("videos/repair"), 204);
        assertThat(shown().at("/topics/1/videoId").asText()).isEqualTo(B);
    }

    @Test
    void aLearnerGetsFiveSearchesADay() throws Exception {
        List<Map<String, String>> topics = new ArrayList<>(IntStream.range(0, 6).mapToObj(i -> added("New " + i)).toList());
        assertThat(edit(token, "T", 0, 429, topics).get("message").asText()).contains("5");
        assertThat(names()).hasSize(3); // nothing was changed
        topics.set(5, added("New 5", LINK));
        edit(token, "T", 0, 200, topics);

        // Removing them again doesn't give the searches back
        edit(token, "T", 1, 200, List.of(added("Other", LINK)));
        edit(token, "T", 2, 429, List.of(added("Another")));
        clock.advance(Duration.ofHours(24));
        edit(token, "T", 2, 200, List.of(added("Another")));
    }

    @Test
    void repeatingAnInterruptedSaveFinishesIt() throws Exception {
        finish("t2");
        List<Map<String, String>> topics = List.of(Map.of("id", "t1", "name", "Basics"), added("Decorators"));
        edit(token, "New title", 0, 200, topics);
        // As if everything after the change of the course itself had been lost
        mongo.updateFirst(new Query(org.springframework.data.mongodb.core.query.Criteria.where("_id").is("t1")), Update.update("name", "Topic t1"), TopicEntity.class);
        mongo.remove(new Query(), "content_videoRepair");

        edit(token, "New title", 0, 200, topics);
        assertThat(names()).containsExactly("Basics", "Decorators");
        assertThat(shown().at("/topics/1/searching").asBoolean()).isTrue();
        assertThat(shown().at("/coursePath/revision").asInt()).isEqualTo(1);
    }

    @Test
    void progressIsCorrectedWhenItIsReadAfterAnInterruptedSave() throws Exception {
        finish("t1");
        mongo.updateFirst(new Query(), Update.update("topics", List.of("t1", "t9")), CoursePathEntity.class);
        assertThat(covered()).isEqualTo(Map.of("t1", true, "t9", false));
        assertThat(progress().get("readiness").asInt()).isEqualTo(50);
    }

    @Test
    void anOutdatedPageCannotOverwriteNewerChanges() throws Exception {
        edit(0, 200, kept("t1"), added("From tab one", LINK));
        assertThat(edit(0, 409, kept("t1"), added("From tab two", LINK)).get("message").asText()).contains("reload");
        assertThat(names()).containsExactly("Topic t1", "From tab one");
        assertThat(mongo.count(new Query(), TopicEntity.class)).isEqualTo(2);
    }

    @Test
    void onlyTheOwnerCanEditAndOnlyWhileLearningAlone() throws Exception {
        String eve = verifiedUser("eve@example.com");
        edit(eve, "Mine", 0, 404, List.of(kept("t1")));
        as(token, put(COURSE + "/c1/published"), Map.of("published", true), 200);
        edit(eve, "Mine", 0, 403, List.of(kept("t1")));
        as(eve, post(COURSE + "/enroll"), Map.of("coursePathId", "c1"), 200);
        assertThat(edit(0, 409, kept("t1")).get("message").asText()).contains("copy");
        assertThat(names()).hasSize(3);
    }

    @Test
    void unusableChangesAreRefused() throws Exception {
        mongo.save(TopicEntity.builder().id("foreign").name("Secret").build());
        edit(0, 400);
        edit(0, 400, kept("foreign"));
        edit(0, 400, kept("t1"), Map.of("id", "t1", "name", "Again"));
        edit(0, 400, kept("t1"), added("topic T1!"));
        edit(0, 400, kept("t1"), added(" "));
        for (String link : List.of("https://example.com/watch?v=" + B, "javascript:alert(1)", "https://youtube.com/", "x")) {
            assertThat(edit(0, 400, added("New", link)).get("message").asText()).contains("YouTube");
        }
        for (String title : List.of(" ", "x".repeat(251))) {
            edit(token, title, 0, 400, List.of(kept("t1")));
        }
        edit(token, "T", 0, 400, IntStream.range(0, 16).mapToObj(i -> added("New " + i, LINK)).toList());
        assertThat(names()).containsExactly("Topic t1", "Topic t2", "Topic t3");
        assertThat(shown().at("/coursePath/revision").asInt()).isZero();
    }

    @Test
    void aReviewDoesNotUndoAnEditAndIsAddedOnce() {
        ReviewEntity review = ReviewEntity.builder().reviewerId("u1").rating(4).build();
        mongo.updateFirst(new Query(), Update.update("topics", List.of("t1")).set("reviews", null), CoursePathEntity.class);
        assertThat(courses.addReview("c1", "u1", review)).isEqualTo(1);
        assertThat(courses.addReview("c1", "u1", review)).isZero();
        CoursePathEntity course = courses.findById("c1").orElseThrow();
        assertThat(course.getReviews()).hasSize(1);
        assertThat(course.getTopics()).containsExactly("t1");
    }

    @Test
    void theSearchAllowanceIsDeletedWithTheAccount() throws Exception {
        edit(0, 200, added("Decorators"));
        assertThat(mongo.getCollection("content_searchAllowance").countDocuments()).isEqualTo(1);
        as(token, delete("/api/v1/user/delete"), null, 200);
        assertThat(mongo.getCollection("content_searchAllowance").countDocuments()).isZero();
    }
}

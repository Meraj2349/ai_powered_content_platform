package com.example.skillmateai.content;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.content.entities.*;
import com.example.skillmateai.content.services.CourseCopies;
import com.example.skillmateai.content.services.CourseWriter;
import com.example.skillmateai.user.entities.UserEntity;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.AdditionalAnswers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Eve copies a public course of Ada's. */
class CourseCopyTest extends ApiTest {

    private static final String A = "aaaaaaaaaaa", B = "bbbbbbbbbbb";

    @Autowired CourseWriter writer;
    private String eve;

    @BeforeEach
    void saveCourse() throws Exception {
        eve = verifiedUser("eve@example.com");
        mongo.save(TopicEntity.builder().id("t1").name("Loops").videoInfo(VideoInfo.of(A)).videoReason("Clear")
                .alternativeVideoIds(List.of(B)).tags(List.of("loops")).build());
        mongo.save(TopicEntity.builder().id("t2").name("Lists").videoInfo(VideoInfo.of(B)).prerequisites(List.of("t1")).build());
        mongo.save(CoursePathEntity.builder().id("c1").subject("Python").title("Python Learning Path").targetLevel("beginner")
                .creatorId(userId("ada@example.com")).createdBy("Ada").averageRating(5.0)
                .reviews(List.of(ReviewEntity.builder().reviewerId("x").rating(5).build())).topics(List.of("t1", "t2")).build());
    }

    private String copy(String jwt, String courseId, String key) throws Exception {
        MockHttpServletRequestBuilder request = post(COURSE + "/" + courseId + "/copy");
        if (key != null) request.header("Idempotency-Key", key);
        return as(jwt, request, null, 200).get("coursePathId").asText();
    }

    private JsonNode open(String jwt, String courseId) throws Exception {
        return as(jwt, get(COURSE + "/" + courseId), null, 200);
    }

    private long count(Class<?> type) {
        return mongo.count(new Query(), type);
    }

    @Test
    void takesOverTheLessonsButNotTheReviewsOrProgress() throws Exception {
        String copy = copy(eve, "c1", null);
        JsonNode opened = open(eve, copy);
        assertThat(opened.get("topics").findValuesAsText("name")).containsExactly("Loops", "Lists");
        assertThat(opened.at("/topics/0/videoIds")).hasSize(2);
        assertThat(opened.at("/topics/0/videoReason").asText()).isEqualTo("Clear");
        assertThat(opened.at("/topics/1/prerequisites/0").asText()).isEqualTo(opened.at("/topics/0/id").asText()).isNotEqualTo("t1");

        JsonNode course = opened.get("coursePath");
        assertThat(course.get("title").asText()).isEqualTo("Python Learning Path");
        assertThat(course.get("published").asBoolean(true)).isFalse();
        assertThat(course.get("originalAuthor").asText()).isEqualTo("Ada");
        assertThat(course.get("reviews")).isEmpty();
        assertThat(course.get("averageRating").isNull()).isTrue();
        assertThat(opened.at("/access/owner").asBoolean()).isTrue();

        JsonNode progress = as(eve, get(COURSE + "/progress/" + copy), null, 200).get("progress");
        assertThat(progress.get("readiness").asInt()).isZero();
        assertThat(progress.get("progress")).hasSize(2);
        JsonNode mine = as(eve, get(COURSE + "/mine"), null, 200).get("userCoursePaths");
        assertThat(mine.at("/createdCoursePaths/0/published").asBoolean(true)).isFalse();
        assertThat(mine.get("enrolledCoursePaths")).hasSize(1);
    }

    @Test
    void creditsTheFirstAuthorOfACopiedCopy() throws Exception {
        String copy = copy(eve, "c1", "1");
        assertThat(open(eve, copy(eve, copy, "2")).at("/coursePath/originalAuthor").asText()).isEqualTo("Ada");
    }

    @Test
    void doesNotDependOnTheOriginal() throws Exception {
        String copy = copy(eve, "c1", null);
        UserEntity ada = users.findByEmail("ada@example.com").orElseThrow();
        ada.getRoles().add("ADMIN");
        users.save(ada);
        as(token, delete("/api/v1/admin/course-path/delete"), Map.of("coursePathId", "c1"), 200);
        assertThat(open(eve, copy).get("topics")).hasSize(2);
    }

    @Test
    void aDoubleClickMakesOneCopy() throws Exception {
        String copy = copy(eve, "c1", "click-1");
        assertThat(copy(eve, "c1", "click-1")).isEqualTo(copy);
        assertThat(count(CoursePathEntity.class)).isEqualTo(2);
        assertThat(copy(token, "c1", "click-1")).isNotEqualTo(copy);
        assertThat(copy(eve, "c1", "click-2")).isNotEqualTo(copy);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void anInterruptedCopyIsFinishedByTheNextTry(int fatalInsert) throws Exception {
        AtomicInteger inserts = new AtomicInteger();
        MongoTemplate dying = Mockito.mock(MongoTemplate.class, AdditionalAnswers.delegatesTo(mongo));
        Mockito.doAnswer(call -> {
            if (inserts.incrementAndGet() == fatalInsert) throw new IllegalStateException("killed");
            return mongo.insert((Object) call.getArgument(0));
        }).when(dying).insert(any(Object.class));
        UserEntity user = users.findByEmail("eve@example.com").orElseThrow();
        CoursePathEntity original = mongo.findById("c1", CoursePathEntity.class);
        List<TopicEntity> topics = mongo.findAll(TopicEntity.class);

        assertThatThrownBy(() -> new CourseCopies(new CourseWriter(dying, users, clock), clock).copy(original, topics, user, "k"))
                .hasMessage("killed");
        String copy = copy(eve, "c1", "k");
        assertThat(open(eve, copy).get("topics")).hasSize(2);
        assertThat(count(TopicEntity.class)).isEqualTo(4);
        assertThat(count(CoursePathEntity.class)).isEqualTo(2);
        assertThat(count(UserCourseProgressEntity.class)).isEqualTo(1);
    }
}

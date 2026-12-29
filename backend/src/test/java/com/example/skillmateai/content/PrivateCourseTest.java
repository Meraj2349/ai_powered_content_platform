package com.example.skillmateai.content;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.user.entities.UserEntity;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Ada owns a course that only she may see. */
class PrivateCourseTest extends ApiTest {

    private String stranger;

    @BeforeEach
    void savePrivateCourse() throws Exception {
        stranger = verifiedUser("eve@example.com");
        course(false);
    }

    private void course(Boolean published) {
        mongo.save(TopicEntity.builder().id("t1").name("Loops").build());
        mongo.save(CoursePathEntity.builder().id("c1").subject("Python").title("Python Learning Path").targetLevel("beginner")
                .creatorId(userId("ada@example.com")).published(published).topics(List.of("t1")).build());
    }

    private String admin() throws Exception {
        String jwt = verifiedUser("root@example.com");
        UserEntity root = users.findByEmail("root@example.com").orElseThrow();
        root.getRoles().add("ADMIN");
        users.save(root);
        return jwt;
    }

    private JsonNode publish(String jwt, boolean published, int status) throws Exception {
        return as(jwt, put(COURSE + "/c1/published"), Map.of("published", published), status);
    }

    /** Uses everything that could reveal a course. */
    private void assertReachable(String jwt, boolean reachable) throws Exception {
        int status = reachable ? 200 : 404;
        as(jwt, get(COURSE + "/c1"), null, status);
        as(jwt, get(COURSE + "/topic/t1"), null, status);
        as(jwt, post(COURSE + "/enroll"), Map.of("coursePathId", "c1"), status);
        as(jwt, post(COURSE + "/review"), Map.of("coursePathId", "c1", "rating", 5), status);
        as(jwt, post(COURSE + "/c1/copy"), null, status);
    }

    private int found(String jwt) throws Exception {
        return as(jwt, get(COURSE + "/search").param("query", "python"), null, 200).get("coursePaths").size()
                + as(jwt, get(COURSE + "/similar").param("subject", "Python").param("difficulty", "beginner"), null, 200).get("coursePaths").size();
    }

    @Test
    void doesNotExistForAStranger() throws Exception {
        assertReachable(stranger, false);
        publish(stranger, true, 404);
        assertThat(found(stranger)).isZero();
    }

    @Test
    void worksForItsOwnerButIsNotSuggested() throws Exception {
        assertReachable(token, true);
        assertThat(found(token)).isZero();
    }

    @Test
    void canBeOpenedByAnAdmin() throws Exception {
        String admin = admin();
        as(admin, get(COURSE + "/c1"), null, 200);
        publish(admin, true, 403); // but only its owner decides
        as(admin, delete("/api/v1/admin/course-path/delete"), Map.of("coursePathId", "c1"), 200);
    }

    @Test
    void olderCoursesStayPublic() throws Exception {
        course(null);
        assertThat(found(stranger)).isEqualTo(2);
        assertReachable(stranger, true);
    }

    @Test
    void canBePublishedAndHiddenAgainUntilSomeoneElseEnrolls() throws Exception {
        as(token, post(COURSE + "/enroll"), Map.of("coursePathId", "c1"), 200);
        publish(token, true, 200);
        assertThat(found(stranger)).isEqualTo(2);
        publish(token, false, 200);
        assertThat(found(stranger)).isZero();
        publish(token, true, 200);
        assertReachable(stranger, true);
        assertThat(publish(token, false, 409).get("message").asText()).contains("enrolled");
        as(stranger, get(COURSE + "/c1"), null, 200);
    }

    @Test
    void tellsTheOwnerWhatTheyCanDo() throws Exception {
        course(true);
        assertThat(as(token, get(COURSE + "/c1"), null, 200).get("access")).isEqualTo(json.readTree("{\"owner\": true, \"editable\": true, \"maxTopics\": 15}"));
        as(stranger, post(COURSE + "/enroll"), Map.of("coursePathId", "c1"), 200);
        assertThat(as(token, get(COURSE + "/c1"), null, 200).get("access")).isEqualTo(json.readTree("{\"owner\": true, \"editable\": false, \"maxTopics\": 15}"));
        assertThat(as(stranger, get(COURSE + "/c1"), null, 200).get("access")).isEqualTo(json.readTree("{\"owner\": false, \"editable\": false, \"maxTopics\": 15}"));
    }

    @Test
    void isDeletedTogetherWithItsOwnerWhilePublicCoursesStay() throws Exception {
        mongo.save(TopicEntity.builder().id("t2").name("Lists").build());
        mongo.save(CoursePathEntity.builder().id("c2").title("Public").creatorId(userId("ada@example.com")).topics(List.of("t2")).build());
        as(token, delete("/api/v1/user/delete"), null, 200);
        assertThat(mongo.findAll(CoursePathEntity.class)).extracting(CoursePathEntity::getId).containsExactly("c2");
        assertThat(mongo.findAll(TopicEntity.class)).extracting(TopicEntity::getId).containsExactly("t2");
    }
}

package com.example.skillmateai;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.GenerationJobEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.user.repositories.UserVerificationRepository;
import com.example.skillmateai.user.services.VerificationEmailService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Runs the real API against MongoDB (MONGODB_HOST / MONGODB_PORT, default localhost:27017). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {

    private static final String AUTH = "/api/v1/auth";
    private static final String COURSE = "/api/v1/content/course-path";
    private static final String PASSWORD = "password123";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MongoTemplate mongo;
    @Autowired UserRepository users;
    @Autowired UserVerificationRepository verifications;
    @MockitoBean VerificationEmailService emails;

    @BeforeEach
    void clean() {
        // Documents only: dropping collections would drop the unique indexes too
        mongo.getCollectionNames().forEach(name -> mongo.remove(new Query(), name));
    }

    private JsonNode call(MockHttpServletRequestBuilder request, String token, Object body, int status) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return json.readTree(mvc.perform(request).andExpect(status().is(status)).andReturn().getResponse().getContentAsString());
    }

    private JsonNode signup(String email) throws Exception {
        return call(post(AUTH + "/signup"), null, Map.of("email", email, "password", PASSWORD, "firstName", "Ada"), 200);
    }

    private String verifiedUser(String email) throws Exception {
        String token = signup(email).get("jwt").asText();
        UserEntity user = users.findByEmail(email).orElseThrow();
        user.setVerified(true);
        users.save(user);
        return token;
    }

    private void saveCourse(String creatorId) {
        mongo.save(TopicEntity.builder().id("t1").name("One").build());
        mongo.save(TopicEntity.builder().id("t2").name("Two").build());
        mongo.save(CoursePathEntity.builder().id("c1").title("Python Learning Path").targetLevel("beginner")
                .creatorId(creatorId).topics(List.of("t2", "t1")).build());
    }

    @Test
    void unknownAppRoutesAreNotBlockedButApiRoutesNeedAuthentication() throws Exception {
        mvc.perform(get("/api/v1/user/info")).andExpect(status().isUnauthorized());
        mvc.perform(get("/assets/missing.js")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/health-check")).andExpect(status().isOk());
    }

    @Test
    void signupVerifyLoginAndRefresh() throws Exception {
        JsonNode signup = signup("Ada@Example.com");
        String token = signup.get("jwt").asText();
        assertThat(signup.at("/userInfo/email").asText()).isEqualTo("ada@example.com");
        assertThat(signup.at("/userInfo/roles/0").asText()).isEqualTo("USER");
        call(get(COURSE + "/mine"), token, null, 403);

        call(post(AUTH + "/email-verification/code"), token, null, 200);
        String code = verifications.findByUserEmail("ada@example.com").orElseThrow().getVerificationCode();
        call(post(AUTH + "/email-verification/verify"), token, Map.of("verificationCode", "wrong"), 400);
        call(post(AUTH + "/email-verification/verify"), token, Map.of("verificationCode", code), 200);
        call(get(COURSE + "/mine"), token, null, 200);

        JsonNode login = call(post(AUTH + "/login"), null, Map.of("email", "ADA@example.com", "password", PASSWORD), 200);
        call(post(AUTH + "/login"), null, Map.of("email", "ada@example.com", "password", "nope12345"), 401);
        call(get(AUTH + "/refresh").param("refreshToken", login.get("refreshToken").asText()), null, null, 200);
        call(get(AUTH + "/refresh").param("refreshToken", login.get("jwt").asText()), null, null, 401);
    }

    @Test
    void forgottenPasswordCanBeReset() throws Exception {
        signup("ada@example.com");
        call(post(AUTH + "/forget-password/code"), null, Map.of("email", "ada@example.com"), 200);
        String code = verifications.findByUserEmail("ada@example.com").orElseThrow().getVerificationCode();

        // A rejected password must not use up the code
        call(post(AUTH + "/forget-password/verify-and-reset"), null,
                Map.of("email", "ada@example.com", "verificationCode", code, "newPassword", "short"), 400);
        call(post(AUTH + "/forget-password/verify-and-reset"), null,
                Map.of("email", "ada@example.com", "verificationCode", code, "newPassword", "newpassword1"), 200);
        call(post(AUTH + "/login"), null, Map.of("email", "ada@example.com", "password", "newpassword1"), 200);
    }

    @Test
    void profileUpdatesAndDeletedAccountsCanSignUpAgain() throws Exception {
        String token = signup("ada@example.com").get("jwt").asText();
        call(patch("/api/v1/user/update/name"), token, Map.of("newFirstName", "Grace"), 200);
        call(patch("/api/v1/user/update/password"), token, Map.of("oldPassword", "wrong", "newPassword", "newpassword1"), 400);
        assertThat(call(get("/api/v1/user/info"), token, null, 200).at("/userInfo/firstName").asText()).isEqualTo("Grace");

        call(delete("/api/v1/user/delete"), token, null, 200);
        call(get("/api/v1/user/info"), token, null, 401);
        signup("ada@example.com");
    }

    @Test
    void enrollLearnAndReview() throws Exception {
        String token = verifiedUser("ada@example.com");
        saveCourse(null);

        assertThat(call(get(COURSE + "/search").param("query", "python"), token, null, 200).at("/coursePaths/0/id").asText()).isEqualTo("c1");
        JsonNode course = call(get(COURSE + "/c1"), token, null, 200);
        assertThat(course.get("topics").findValuesAsText("name")).containsExactly("Two", "One");

        String progressId = call(post(COURSE + "/enroll"), token, Map.of("coursePathId", "c1"), 200).at("/data/progressId").asText();
        call(post(COURSE + "/enroll"), token, Map.of("coursePathId", "c1"), 400);
        call(post(COURSE + "/progress/toggle-topic-status"), token, Map.of("progressId", progressId, "topicId", "t1"), 200);
        assertThat(call(get(COURSE + "/mine"), token, null, 200).at("/userCoursePaths/enrolledCoursePaths/0/readiness").asInt()).isEqualTo(50);

        call(post(COURSE + "/review"), token, Map.of("coursePathId", "c1", "rating", 4), 200);
        call(post(COURSE + "/review"), token, Map.of("coursePathId", "c1", "rating", 5), 400);
    }

    /** Accepts every generation request the way the analyzer does. */
    private static final HttpServer ANALYZER = startAnalyzer();

    private static HttpServer startAnalyzer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/v1/generate-course-path", exchange -> {
                byte[] body = "{\"success\": true, \"requestId\": \"r1\"}".getBytes();
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(202, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void analyzer(DynamicPropertyRegistry registry) {
        registry.add("aiAnalyzer.baseUrl", () -> "http://localhost:" + ANALYZER.getAddress().getPort());
    }

    @Test
    void generationIsAcceptedOnlyForVerifiedUsersWithValidInput() throws Exception {
        call(post(COURSE + "/generate"), null, Map.of("subject", "Python", "difficulty", "beginner"), 401);
        String unverified = signup("new@example.com").get("jwt").asText();
        call(post(COURSE + "/generate"), unverified, Map.of("subject", "Python", "difficulty", "beginner"), 403);

        String token = verifiedUser("ada@example.com");
        call(post(COURSE + "/generate"), token, Map.of("subject", " ", "difficulty", "beginner"), 400);
        call(post(COURSE + "/generate"), token, Map.of("subject", "x".repeat(201), "difficulty", "beginner"), 400);
        JsonNode accepted = call(post(COURSE + "/generate"), token, Map.of("subject", "Python", "difficulty", "Beginner"), 202);
        assertThat(accepted.get("requestId").asText()).isNotBlank();
    }

    @Test
    void generationJobsArePrivateAndGoStale() throws Exception {
        String owner = verifiedUser("ada@example.com");
        String other = verifiedUser("eve@example.com");
        GenerationJobEntity job = new GenerationJobEntity();
        job.setId("j1");
        job.setUserEmail("ada@example.com");
        job.setStatus("RUNNING");
        job.setUpdatedAt(System.currentTimeMillis());
        mongo.save(job);

        call(get(COURSE + "/generate/status/j1"), other, null, 404);
        assertThat(call(get(COURSE + "/generate/status/j1"), owner, null, 200).at("/job/status").asText()).isEqualTo("RUNNING");
        job.setUpdatedAt(0);
        mongo.save(job);
        assertThat(call(get(COURSE + "/generate/status/j1"), owner, null, 200).at("/job/status").asText()).isEqualTo("FAILED");
        call(post(COURSE + "/generate"), owner, Map.of("subject", "Python", "difficulty", "expert"), 400);
    }

    @Test
    void adminAccessAndCascadingDelete() throws Exception {
        String learner = verifiedUser("ada@example.com");
        String admin = verifiedUser("root@example.com");
        call(get("/api/v1/admin/users"), learner, null, 403);
        UserEntity root = users.findByEmail("root@example.com").orElseThrow();
        root.getRoles().add("ADMIN");
        users.save(root);
        assertThat(call(get("/api/v1/admin/users"), admin, null, 200).get("totalCount").asInt()).isEqualTo(2);

        saveCourse(root.getId());
        call(post(COURSE + "/enroll"), learner, Map.of("coursePathId", "c1"), 200);
        call(delete("/api/v1/admin/course-path/delete"), admin, Map.of("coursePathId", "c1"), 200);
        assertThat(users.findByEmail("ada@example.com").orElseThrow().getEnrolledCoursePaths()).isEmpty();
        assertThat(mongo.count(new Query(), TopicEntity.class)).isZero();

        String learnerId = users.findByEmail("ada@example.com").orElseThrow().getId();
        call(delete("/api/v1/admin/user/delete"), admin, Map.of("userId", learnerId), 200);
        signup("ada@example.com");
    }
}

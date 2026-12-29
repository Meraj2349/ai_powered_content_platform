package com.example.skillmateai;

import com.example.skillmateai.generation.WorkerWaker;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.user.services.VerificationEmailService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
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
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Starts the app and offers the requests that several API tests need. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ApiTest.ClockConfiguration.class)
public abstract class ApiTest {

    protected static final String COURSE = "/api/v1/content/course-path";
    protected static final String KEY = "test-analyzer-key";

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected MongoTemplate mongo;
    @Autowired protected UserRepository users;
    @Autowired protected MutableClock clock;
    @MockitoBean protected VerificationEmailService emails;
    @MockitoBean protected WorkerWaker waker;
    /** Belongs to Ada, a verified user. */
    protected String token;

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        mongo.getCollectionNames().forEach(name -> mongo.remove(new Query(), name));
        token = verifiedUser("ada@example.com");
    }

    protected JsonNode send(MockHttpServletRequestBuilder request, Object body, int status) throws Exception {
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        String answer = mvc.perform(request).andExpect(status().is(status)).andReturn().getResponse().getContentAsString();
        return answer.isEmpty() ? json.nullNode() : json.readTree(answer);
    }

    protected String verifiedUser(String email) throws Exception {
        String jwt = send(post("/api/v1/auth/signup"),
                Map.of("email", email, "password", "password123", "firstName", "Ada"), 200).get("jwt").asText();
        UserEntity user = users.findByEmail(email).orElseThrow();
        user.setVerified(true);
        users.save(user);
        return jwt;
    }

    /** Sends a request as the user the token belongs to. */
    protected JsonNode as(String jwt, MockHttpServletRequestBuilder request, Object body, int status) throws Exception {
        return send(request.header("Authorization", "Bearer " + jwt), body, status);
    }

    protected String userId(String email) {
        return users.findByEmail(email).orElseThrow().getId();
    }

    protected JsonNode work(String path, Object body, int status) throws Exception {
        return send(post("/internal/" + path).header("X-API-Key", KEY), body, status);
    }

    protected ObjectNode example(String name) throws Exception {
        return (ObjectNode) json.readTree(Files.readString(Path.of("../contracts", name + ".json")));
    }
}

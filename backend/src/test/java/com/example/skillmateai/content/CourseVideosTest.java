package com.example.skillmateai.content;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.video.domain.Video;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Which video each learner sees, and switching to another one. */
class CourseVideosTest extends ApiTest {

    private static final String A = "aaaaaaaaaaa", B = "bbbbbbbbbbb", C = "ccccccccccc";
    private String progressId;

    @BeforeEach
    void createCourse() throws Exception {
        mongo.save(TopicEntity.builder().id("t1").name("Loops").alternativeVideoIds(List.of(B, C))
                .videoInfo(VideoInfo.builder().youtubeUrl("https://www.youtube.com/watch?v=" + A).build()).build());
        mongo.save(TopicEntity.builder().id("t2").name("Files")
                .videoInfo(VideoInfo.builder().youtubeUrl("https://youtu.be/" + C).startTime(30).build()).build());
        mongo.save(TopicEntity.builder().id("t3").name("No video").build());
        mongo.save(CoursePathEntity.builder().id("c1").title("Python").topics(List.of("t1", "t2", "t3")).build());
        progressId = enroll(token);
    }

    private String enroll(String jwt) throws Exception {
        return send(post(COURSE + "/enroll").header("Authorization", "Bearer " + jwt), Map.of("coursePathId", "c1"), 200)
                .at("/data/progressId").asText();
    }

    private JsonNode topic(String jwt, int position) throws Exception {
        return send(get(COURSE + "/c1").header("Authorization", "Bearer " + jwt), null, 200).get("topics").get(position);
    }

    private String shown(String jwt) throws Exception {
        return topic(jwt, 0).get("videoId").asText();
    }

    private void choose(String jwt, String topicId, String videoId, int status) throws Exception {
        send(put(COURSE + "/progress/" + progressId + "/topics/" + topicId + "/video")
                .header("Authorization", "Bearer " + jwt), Map.of("videoId", videoId), status);
    }

    private void unavailable(String... ids) {
        for (String id : ids) mongo.save(Video.builder().id(id).available(false).build());
    }

    private List<String> choices(int position) throws Exception {
        return json.convertValue(topic(token, position).get("videoIds"), json.getTypeFactory().constructCollectionType(List.class, String.class));
    }

    @Test
    void theMainVideoIsShownFirstAndTheOthersCanBeChosen() throws Exception {
        assertThat(shown(token)).isEqualTo(A);
        assertThat(choices(0)).containsExactly(A, B, C);
        assertThat(topic(token, 0).get("name").asText()).isEqualTo("Loops");
    }

    @Test
    void olderCoursesKeepTheirVideoAndItsStart() throws Exception {
        assertThat(choices(1)).containsExactly(C);
        assertThat(topic(token, 1).at("/videoInfo/startTime").asInt()).isEqualTo(30);
        assertThat(topic(token, 2).get("videoId").isNull()).isTrue();
        assertThat(choices(2)).isEmpty();
    }

    @Test
    void aChoiceIsKeptAndAffectsOnlyThatLearner() throws Exception {
        String other = verifiedUser("eve@example.com");
        enroll(other);
        choose(token, "t1", B, 200);
        assertThat(shown(token)).isEqualTo(B);
        assertThat(shown(other)).isEqualTo(A);
        assertThat(choices(0)).containsExactly(A, B, C);
    }

    @Test
    void videosThatAreGoneAreReplacedByTheNextOne() throws Exception {
        choose(token, "t1", B, 200);
        unavailable(B);
        assertThat(shown(token)).isEqualTo(A);
        unavailable(A);
        assertThat(shown(token)).isEqualTo(C);
        choose(token, "t1", A, 400);
        unavailable(C);
        assertThat(topic(token, 0).get("videoId").isNull()).isTrue();
    }

    @Test
    void onlyOwnProgressAndOfferedVideosAreAccepted() throws Exception {
        choose(token, "t1", "ddddddddddd", 400);
        choose(token, "t2", A, 400);
        choose(token, "missing", A, 404);
        choose(verifiedUser("eve@example.com"), "t1", B, 403);
        assertThat(shown(token)).isEqualTo(A);
    }

    @Test
    void markingATopicDoneKeepsTheChoice() throws Exception {
        choose(token, "t1", B, 200);
        JsonNode data = send(post(COURSE + "/progress/toggle-topic-status").header("Authorization", "Bearer " + token),
                Map.of("progressId", progressId, "topicId", "t1"), 200).get("data");
        assertThat(data.get("isCovered").asBoolean()).isTrue();
        assertThat(data.get("newReadiness").asInt()).isEqualTo(33);
        choose(token, "t1", C, 200);
        JsonNode progress = send(get(COURSE + "/progress/c1").header("Authorization", "Bearer " + token), null, 200).get("progress");
        assertThat(progress.at("/progress/0/covered").asBoolean()).isTrue();
        assertThat(progress.get("readiness").asInt()).isEqualTo(33);
        assertThat(shown(token)).isEqualTo(C);
    }
}

package com.example.skillmateai.generation;

import com.example.skillmateai.MutableClock;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.services.CourseWriter;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.generation.domain.TopicResult;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.video.Videos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.AdditionalAnswers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;

@DataMongoTest
@ActiveProfiles("test")
class CourseAssemblerTest {

    @Autowired MongoTemplate mongo;
    @Autowired UserRepository users;
    private final MutableClock clock = new MutableClock();

    @BeforeEach
    void setUp() {
        mongo.getCollectionNames().forEach(name -> mongo.remove(new Query(), name));
        UserEntity user = new UserEntity();
        user.setId("u1");
        user.setEmail("ada@example.com");
        user.setPassword("x");
        user.setFirstName("Ada");
        users.save(user);
    }

    private static GenerationJob job() {
        GenerationJob job = new GenerationJob();
        job.setId("j1");
        job.setUserId("u1");
        job.setSubject("Python");
        job.setDifficulty("beginner");
        job.setPlannedTopics(List.of("Variables", "Rare topic", "The Loops"));
        job.setResults(Map.of(
                "0", new TopicResult("aaaaaaaaaaa", "Clear", List.of("ccccccccccc")),
                "1", new TopicResult(null, null, null),
                "2", new TopicResult("bbbbbbbbbbb", "Short", null)));
        return job;
    }

    private Videos videos() {
        return new Videos(mongo, clock, Duration.ofDays(7), Duration.ofDays(1));
    }

    private String assemble() {
        return new CourseAssembler(users, videos(), clock, new CourseWriter(mongo, users, clock)).assemble(job()).orElseThrow();
    }

    private void assertComplete(String courseId) {
        CoursePathEntity course = mongo.findAll(CoursePathEntity.class).getFirst();
        assertThat(mongo.count(new Query(), CoursePathEntity.class)).isEqualTo(1);
        assertThat(mongo.count(new Query(), TopicEntity.class)).isEqualTo(2);
        assertThat(course.getId()).isEqualTo(courseId);
        assertThat(course.getTopics()).hasSize(2);
        UserEntity user = users.findById("u1").orElseThrow();
        assertThat(user.getCreatedCoursePaths()).containsExactly(courseId);
        assertThat(user.getEnrolledCoursePaths()).containsExactly(courseId);
        assertThat(mongo.findAll(UserCourseProgressEntity.class)).singleElement()
                .satisfies(p -> assertThat(p.getProgress()).hasSize(2));
    }

    @Test
    void buildsTheCourseFromTopicsThatHaveAVideo() {
        String courseId = assemble();
        assertComplete(courseId);

        CoursePathEntity course = mongo.findById(courseId, CoursePathEntity.class);
        assertThat(course.getTitle()).isEqualTo("Python Learning Path");
        assertThat(course.getCreatorId()).isEqualTo("u1");
        assertThat(course.getSubject()).isEqualTo("Python");
        assertThat(course.getCreatedBy()).isEqualTo("Ada");
        assertThat(mongo.findById(course.getTopics().getFirst(), TopicEntity.class).getAlternativeVideoIds()).containsExactly("ccccccccccc");
        clock.advance(Duration.ofDays(7));
        assertThat(videos().claimDue()).containsExactlyInAnyOrder("aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc");
        TopicEntity loops = mongo.findById(course.getTopics().get(1), TopicEntity.class);
        assertThat(loops.getName()).isEqualTo("The Loops");
        assertThat(loops.getVideoReason()).isEqualTo("Short");
        assertThat(loops.getDescription()).isNull(); // would only repeat the name
        assertThat(loops.getPrerequisites()).containsExactly(course.getTopics().get(0));
        assertThat(loops.getTags()).containsExactly("loops");
        assertThat(loops.getVideoInfo().getYoutubeUrl()).isEqualTo("https://www.youtube.com/watch?v=bbbbbbbbbbb");
        // YouTube's own data may only be kept for a limited time
        assertThat(loops.getVideoInfo().getTitle()).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void finishesProperlyAfterDyingBeforeAnyWrite(int fatalInsert) {
        AtomicInteger inserts = new AtomicInteger();
        MongoTemplate dying = Mockito.mock(MongoTemplate.class, AdditionalAnswers.delegatesTo(mongo));
        Mockito.doAnswer(call -> {
            if (inserts.incrementAndGet() == fatalInsert) throw new IllegalStateException("killed");
            return mongo.insert((Object) call.getArgument(0));
        }).when(dying).insert(any(Object.class));

        assertThatThrownBy(() -> new CourseAssembler(users, videos(), clock, new CourseWriter(dying, users, clock)).assemble(job())).hasMessage("killed");
        assertComplete(assemble());
    }

    @Test
    void repeatingItKeepsTheLearnersProgress() {
        String courseId = assemble();
        UserCourseProgressEntity progress = mongo.findAll(UserCourseProgressEntity.class).getFirst();
        progress.setReadiness(50);
        mongo.save(progress);
        assertComplete(assemble());
        assertThat(mongo.findAll(UserCourseProgressEntity.class).getFirst().getReadiness()).isEqualTo(50);
        assertThat(courseId).isEqualTo(assemble());
    }

    @Test
    void nothingIsStoredForADeletedUser() {
        users.deleteById("u1");
        assertThat(new CourseAssembler(users, videos(), clock, new CourseWriter(mongo, users, clock)).assemble(job())).isEmpty();
        assertThat(mongo.count(new Query(), CoursePathEntity.class)).isZero();
        assertThat(mongo.count(new Query(), TopicEntity.class)).isZero();
    }

    @Test
    void aUserDeletedHalfwayIsNotRecreatedAndLeavesNoProgressBehind() {
        UserRepository deletedLater = Mockito.mock(UserRepository.class, AdditionalAnswers.delegatesTo(users));
        Mockito.doAnswer(call -> {
            users.deleteById("u1");
            return users.addCreatedCourse(call.getArgument(0), call.getArgument(1));
        }).when(deletedLater).addCreatedCourse(any(), any());

        assertThat(new CourseAssembler(deletedLater, videos(), clock, new CourseWriter(mongo, deletedLater, clock)).assemble(job())).isEmpty();
        assertThat(users.count()).isZero();
        assertThat(mongo.count(new Query(), UserCourseProgressEntity.class)).isZero();
        assertThat(mongo.count(new Query(), CoursePathEntity.class)).isZero();
        assertThat(mongo.count(new Query(), TopicEntity.class)).isZero();
    }
}

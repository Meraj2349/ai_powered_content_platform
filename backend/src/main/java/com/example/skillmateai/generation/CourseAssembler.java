package com.example.skillmateai.generation;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.ProgressEntry;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.generation.domain.TopicResult;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.video.Videos;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Turns a finished job into a course its creator is enrolled in.
 *
 * <p>There is no transaction, since those need a MongoDB replica set. Instead every ID is derived from
 * the job and existing records are left alone, so after an interruption the same call finishes the rest.
 */
@Component
@RequiredArgsConstructor
class CourseAssembler {

    private static final Set<String> COMMON_WORDS = Set.of("and", "the", "for", "with");
    private static final int MAX_TAGS = 5;

    private final MongoTemplate mongo;
    private final UserRepository users;
    private final Videos videos;
    private final Clock clock;

    /** Returns the course ID, or nothing if the user no longer exists. */
    Optional<String> assemble(GenerationJob job) {
        Optional<UserEntity> creator = users.findById(job.getUserId());
        if (creator.isEmpty()) {
            return Optional.empty();
        }
        List<TopicEntity> topics = topics(job);
        CoursePathEntity course = course(job, creator.get(), topics);
        UserCourseProgressEntity progress = progress(job, course);

        topics.forEach(this::insertIfMissing);
        videos.registerPlayable(topics.stream().flatMap(topic -> topic.getAllVideoIds().stream()).toList());
        insertIfMissing(course);
        insertIfMissing(progress);
        users.addCreatedCourse(job.getUserId(), course.getId());
        if (!users.existsById(job.getUserId())) {
            // The account was deleted while the records above were being written
            mongo.remove(progress);
            mongo.remove(course);
            topics.forEach(mongo::remove);
            return Optional.empty();
        }
        return Optional.of(course.getId());
    }

    private void insertIfMissing(Object document) {
        try {
            mongo.insert(document);
        } catch (DuplicateKeyException e) {
            // Written before an interruption, and possibly used since
        }
    }

    private static List<TopicEntity> topics(GenerationJob job) {
        List<TopicEntity> topics = new ArrayList<>();
        for (int i = 0; i < job.getPlannedTopics().size(); i++) {
            TopicResult result = job.getResults().get(String.valueOf(i));
            if (!result.hasVideo()) {
                continue;
            }
            String name = job.getPlannedTopics().get(i);
            topics.add(TopicEntity.builder()
                    .id("topic-" + job.getId() + "-" + i)
                    .name(name)
                    .description("Learn about " + name + " - " + result.reason())
                    // No title or length: YouTube limits how long its data may be stored
                    .videoInfo(VideoInfo.builder().youtubeUrl("https://www.youtube.com/watch?v=" + result.videoId()).build())
                    .alternativeVideoIds(result.alternativeVideoIds())
                    .prerequisites(topics.isEmpty() ? List.of() : List.of(topics.getLast().getId()))
                    .tags(tags(name))
                    .build());
        }
        return topics;
    }

    private static List<String> tags(String topicName) {
        return Arrays.stream(topicName.toLowerCase().split("[^\\p{L}\\p{N}_]+"))
                .filter(word -> word.length() > 2 && !COMMON_WORDS.contains(word))
                .limit(MAX_TAGS)
                .toList();
    }

    private CoursePathEntity course(GenerationJob job, UserEntity creator, List<TopicEntity> topics) {
        return CoursePathEntity.builder()
                .id("course-" + job.getId())
                .creatorId(creator.getId())
                .createdBy(creator.getFirstName())
                .subject(job.getSubject())
                .title(job.getSubject() + " Learning Path")
                .description("A step-by-step learning path for mastering %s at %s level."
                        .formatted(job.getSubject(), job.getDifficulty()))
                .targetLevel(job.getDifficulty())
                .createdAt(clock.millis())
                .topics(topics.stream().map(TopicEntity::getId).toList())
                .reviews(new ArrayList<>())
                .build();
    }

    private UserCourseProgressEntity progress(GenerationJob job, CoursePathEntity course) {
        return UserCourseProgressEntity.builder()
                .id("progress-" + job.getId())
                .userId(job.getUserId())
                .coursePathId(course.getId())
                .startedAt(clock.millis())
                .readiness(0)
                .progress(course.getTopics().stream()
                        .map(id -> ProgressEntry.builder().topicId(id).lastUpdated(clock.millis()).build()).toList())
                .build();
    }
}

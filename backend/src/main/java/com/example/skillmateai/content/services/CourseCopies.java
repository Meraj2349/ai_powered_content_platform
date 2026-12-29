package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.user.entities.UserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Gives a learner their own, private version of a course. */
@Service
@RequiredArgsConstructor
public class CourseCopies {

    private final CourseWriter writer;
    private final Clock clock;

    /** Returns the ID of the copy. Repeating a request with the same key returns the same copy. */
    public String copy(CoursePathEntity original, List<TopicEntity> originalTopics, UserEntity user, String requestKey) {
        String key = requestKey == null || requestKey.isBlank() ? UUID.randomUUID().toString() : requestKey;
        String copyId = derivedId(user.getId(), original.getId(), key);
        List<String> kept = originalTopics.stream().map(TopicEntity::getId).toList();
        // The topics get records of their own, because deleting a course deletes its topics
        List<TopicEntity> topics = originalTopics.stream().map(topic -> TopicEntity.builder()
                .id(topicId(copyId, topic.getId()))
                .name(topic.getName())
                .description(topic.getDescription())
                .videoInfo(topic.getVideoInfo())
                .videoReason(topic.getVideoReason())
                .alternativeVideoIds(topic.getAlternativeVideoIds())
                .prerequisites(topic.getPrerequisites() == null ? List.of() : topic.getPrerequisites().stream()
                        .filter(kept::contains).map(id -> topicId(copyId, id)).toList())
                .estimatedTimeMin(topic.getEstimatedTimeMin())
                .tags(topic.getTags())
                .build()).toList();
        CoursePathEntity course = CoursePathEntity.builder()
                .id("course-" + copyId)
                .creatorId(user.getId())
                .createdBy(user.getFirstName())
                .originalAuthor(original.getOriginalAuthor() != null ? original.getOriginalAuthor() : original.getCreatedBy())
                .published(false)
                .subject(original.subjectOrTitle())
                .title(original.getTitle())
                .description(original.getDescription())
                .targetLevel(original.getTargetLevel())
                .createdAt(clock.millis())
                .topics(topics.stream().map(TopicEntity::getId).toList())
                .reviews(new ArrayList<>())
                .build();
        if (!writer.save(course, topics)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
        }
        return course.getId();
    }

    private static String topicId(String copyId, String originalTopicId) {
        return "topic-" + derivedId(copyId, originalTopicId);
    }

    private static String derivedId(String... parts) {
        return UUID.nameUUIDFromBytes(String.join("\n", parts).getBytes(StandardCharsets.UTF_8)).toString();
    }
}

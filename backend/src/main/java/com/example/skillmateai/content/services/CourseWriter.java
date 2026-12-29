package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.ProgressEntry;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;

/**
 * Stores a new course its creator is enrolled in.
 *
 * <p>There is no transaction, since those need a MongoDB replica set. Instead callers derive every ID from
 * the request, and existing records are left alone, so after an interruption the same call finishes the rest.
 */
@Component
@RequiredArgsConstructor
public class CourseWriter {

    private final MongoTemplate mongo;
    private final UserRepository users;
    private final Clock clock;

    /** Returns false, leaving nothing behind, if the creator's account no longer exists. */
    public boolean save(CoursePathEntity course, List<TopicEntity> topics) {
        String userId = course.getCreatorId();
        UserCourseProgressEntity progress = UserCourseProgressEntity.builder()
                .id(course.getId().replaceFirst("^course-", "progress-"))
                .userId(userId)
                .coursePathId(course.getId())
                .startedAt(clock.millis())
                .readiness(0)
                .progress(topics.stream()
                        .map(topic -> ProgressEntry.builder().topicId(topic.getId()).lastUpdated(clock.millis()).build()).toList())
                .build();

        topics.forEach(this::insertIfMissing);
        insertIfMissing(course);
        insertIfMissing(progress);
        users.addCreatedCourse(userId, course.getId());
        if (!users.existsById(userId)) {
            // The account was deleted while the records above were being written
            mongo.remove(progress);
            mongo.remove(course);
            topics.forEach(mongo::remove);
            return false;
        }
        return true;
    }

    private void insertIfMissing(Object document) {
        try {
            mongo.insert(document);
        } catch (DuplicateKeyException e) {
            // Written before an interruption, and possibly used since
        }
    }
}

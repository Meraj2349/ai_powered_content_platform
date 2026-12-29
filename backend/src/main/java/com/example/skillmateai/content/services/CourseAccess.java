package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.repositories.CoursePathRepository;
import com.example.skillmateai.content.repositories.UserCourseProgressRepository;
import com.example.skillmateai.content.utilities.TopicNames;
import com.example.skillmateai.user.entities.UserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Decides who may see and change a course. Every read of a single course goes through here. */
@Component
@RequiredArgsConstructor
public class CourseAccess {

    private final CoursePathRepository courses;
    private final UserCourseProgressRepository progress;

    /** What a user can do with a course. It can be edited until somebody else learns with it. */
    public record Access(boolean owner, boolean editable, int maxTopics) {}

    /** A private course is reported as missing, so that nobody learns that it exists. */
    public CoursePathEntity findVisible(String courseId, UserEntity user) {
        return courses.findById(courseId).filter(course -> isVisible(course, user))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Course path not found"));
    }

    public CoursePathEntity findOwn(String courseId, UserEntity user) {
        CoursePathEntity course = findVisible(courseId, user);
        if (!isOwner(course, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only its creator can change this course");
        }
        return course;
    }

    /** Topics are as visible as the courses they are in. */
    public void requireVisibleTopic(String topicId, UserEntity user) {
        List<CoursePathEntity> containing = courses.findByTopicsContaining(topicId);
        if (!containing.isEmpty() && containing.stream().noneMatch(course -> isVisible(course, user))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Topic not found");
        }
    }

    public Access of(CoursePathEntity course, UserEntity user) {
        boolean owner = isOwner(course, user);
        return new Access(owner, owner && !hasOtherLearners(course), maxTopics(course));
    }

    /** The limit of the course's level, or more if the course already is longer. */
    static int maxTopics(CoursePathEntity course) {
        return Math.max(TopicNames.maxFor(course.getTargetLevel()), course.getTopics() == null ? 0 : course.getTopics().size());
    }

    public boolean hasOtherLearners(CoursePathEntity course) {
        return progress.existsByCoursePathIdAndUserIdNot(course.getId(), course.getCreatorId());
    }

    private static boolean isVisible(CoursePathEntity course, UserEntity user) {
        return !Boolean.FALSE.equals(course.getPublished()) || isOwner(course, user)
                || (user.getRoles() != null && user.getRoles().contains("ADMIN"));
    }

    private static boolean isOwner(CoursePathEntity course, UserEntity user) {
        return user.getId().equals(course.getCreatorId());
    }
}

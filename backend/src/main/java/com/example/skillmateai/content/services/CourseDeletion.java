package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.repositories.CoursePathRepository;
import com.example.skillmateai.content.repositories.TopicRepository;
import com.example.skillmateai.content.repositories.UserCourseProgressRepository;
import com.example.skillmateai.user.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Removes courses with everything that belongs to them. */
@Service
@RequiredArgsConstructor
@Slf4j
public class CourseDeletion {

    private final CoursePathRepository courses;
    private final TopicRepository topics;
    private final UserCourseProgressRepository progress;
    private final UserRepository users;

    public void delete(CoursePathEntity course) {
        if (course.getTopics() != null) {
            topics.deleteAllById(course.getTopics());
        }
        progress.deleteAll(progress.findByCoursePathId(course.getId()));
        users.removeCourseFromAllUsers(course.getId());
        courses.delete(course);
        log.info("Deleted course {}", course.getId());
    }

    /** Nobody but their creator can use private courses. */
    public void deletePrivateCoursesOf(String userId) {
        courses.findByCreatorId(userId).stream().filter(course -> Boolean.FALSE.equals(course.getPublished())).forEach(this::delete);
    }
}

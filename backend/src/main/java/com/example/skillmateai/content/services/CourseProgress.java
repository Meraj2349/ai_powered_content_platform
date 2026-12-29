package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.ProgressEntry;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import com.example.skillmateai.content.repositories.UserCourseProgressRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Keeps learners' progress in line with the topics of the course. */
@Component
@RequiredArgsConstructor
public class CourseProgress {

    private final UserCourseProgressRepository progress;

    void alignAll(CoursePathEntity course) {
        progress.findByCoursePathId(course.getId()).forEach(record -> align(record, course));
    }

    /**
     * Drops topics that are no longer in the course and adds new ones. Each change is made on its own, so a
     * topic the learner finishes at the same moment isn't lost.
     */
    UserCourseProgressEntity align(UserCourseProgressEntity record, CoursePathEntity course) {
        List<String> topics = course.getTopics() == null ? List.of() : course.getTopics();
        Set<String> recorded = new HashSet<>();
        record.getProgress().forEach(entry -> recorded.add(entry.getTopicId()));
        if (recorded.equals(Set.copyOf(topics))) {
            return record;
        }
        progress.removeTopicsNotIn(record.getId(), topics);
        topics.stream().filter(id -> !recorded.contains(id)).forEach(id -> progress.addTopic(record.getId(), id,
                ProgressEntry.builder().topicId(id).lastUpdated(System.currentTimeMillis()).build()));
        updateReadiness(record.getId());
        return progress.findById(record.getId()).orElse(record);
    }

    /** Returns the record with its new readiness: the percentage of topics that are done. */
    UserCourseProgressEntity updateReadiness(String progressId) {
        UserCourseProgressEntity record = progress.findById(progressId).orElseThrow();
        List<ProgressEntry> entries = record.getProgress();
        long covered = entries.stream().filter(ProgressEntry::isCovered).count();
        int readiness = entries.isEmpty() ? 0 : (int) (covered * 100 / entries.size());
        progress.updateReadiness(progressId, readiness);
        record.setReadiness(readiness);
        return record;
    }
}

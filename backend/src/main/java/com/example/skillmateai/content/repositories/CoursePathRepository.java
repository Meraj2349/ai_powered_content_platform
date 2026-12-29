package com.example.skillmateai.content.repositories;

import com.example.skillmateai.content.entities.CoursePathEntity;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;

import java.util.List;

public interface CoursePathRepository extends MongoRepository<CoursePathEntity, String> {
    
    List<CoursePathEntity> findByTargetLevel(String targetLevel);
    List<CoursePathEntity> findByCreatedBy(String createdBy);
    List<CoursePathEntity> findByCreatorId(String creatorId);
    List<CoursePathEntity> findByTitleContainingIgnoreCase(String title);
    List<CoursePathEntity> findByTopicsContaining(String topicId);
    
    @Query("{'_id': ?0}")
    @Update("{'$set': {'published': ?1}}")
    void setPublished(String id, boolean published);

    // Fuzzy search methods for similar titles
    @Query("{'title': {$regex: ?0, $options: 'i'}, 'published': {$ne: false}}")
    List<CoursePathEntity> findByTitleRegex(String titlePattern);

    /** Courses about exactly this subject. Those without a subject, which are older, are found by their title. */
    @Query("{'$or': [{'subject': {$regex: ?0, $options: 'i'}}, "
            + "{'subject': null, 'title': {$regex: ?1, $options: 'i'}}], 'targetLevel': {$regex: ?2, $options: 'i'}, 'published': {$ne: false}}")
    List<CoursePathEntity> findBySubjectAndLevel(String subjectPattern, String titlePattern, String levelPattern, Sort sort, Limit limit);
}

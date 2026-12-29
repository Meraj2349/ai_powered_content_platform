package com.example.skillmateai.content.repositories;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.ReviewEntity;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;

import java.util.Arrays;
import java.util.List;

public interface CoursePathRepository extends MongoRepository<CoursePathEntity, String> {
    
    List<CoursePathEntity> findByTargetLevel(String targetLevel);
    List<CoursePathEntity> findByCreatedBy(String createdBy);
    List<CoursePathEntity> findByCreatorId(String creatorId);
    List<CoursePathEntity> findByTitleContainingIgnoreCase(String title);
    List<CoursePathEntity> findByTopicsContaining(String topicId);
    
    /** Returns 0 if the course no longer has this revision. A course that was never edited may have none. */
    default long changeOutline(String id, int revision, String title, List<String> topics) {
        return changeOutline(id, revision == 0 ? Arrays.asList(0, null) : List.of(revision), revision + 1, title, topics);
    }

    @Query("{'_id': ?0, 'revision': {$in: ?1}}")
    @Update("{'$set': {'revision': ?2, 'title': ?3, 'topics': ?4}}")
    long changeOutline(String id, List<Integer> revisions, int nextRevision, String title, List<String> topics);

    /** Adds the review and updates the average. Returns 0 if the user has reviewed the course already. */
    @Query("{'_id': ?0, 'reviews.reviewerId': {$ne: ?1}}")
    @Update(pipeline = {"{'$set': {'reviews': {$concatArrays: [{$ifNull: ['$reviews', []]}, [?2]]}}}",
            "{'$set': {'averageRating': {$avg: '$reviews.rating'}}}"})
    long addReview(String id, String reviewerId, ReviewEntity review);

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

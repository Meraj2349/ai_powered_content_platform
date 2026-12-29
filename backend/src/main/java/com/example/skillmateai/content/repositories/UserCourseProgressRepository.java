package com.example.skillmateai.content.repositories;

import com.example.skillmateai.content.entities.ProgressEntry;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

import java.util.List;
import java.util.Optional;

public interface UserCourseProgressRepository extends MongoRepository<UserCourseProgressEntity, String> {
    
    List<UserCourseProgressEntity> findByUserId(String userId);
    Optional<UserCourseProgressEntity> findByUserIdAndCoursePathId(String userId, String coursePathId);
    List<UserCourseProgressEntity> findByCoursePathId(String coursePathId);
    boolean existsByCoursePathIdAndUserIdNot(String coursePathId, String userId);
    List<UserCourseProgressEntity> findByReadinessGreaterThanEqual(Integer readiness);

    // These change single fields, so that a learner's quick successive actions don't undo each other

    /** Returns 0 if the topic's status isn't "from" any more. */
    @Query("{'_id': ?0, 'progress': {$elemMatch: {'topicId': ?1, 'isCovered': ?2}}}")
    @Update("{'$set': {'progress.$.isCovered': ?3, 'progress.$.lastUpdated': ?4}}")
    long changeCovered(String id, String topicId, boolean from, boolean to, long now);

    @Query("{'_id': ?0}")
    @Update("{'$set': {'readiness': ?1}}")
    void updateReadiness(String id, int readiness);

    @Query("{'_id': ?0, 'progress.topicId': ?1}")
    @Update("{'$set': {'progress.$.videoId': ?2}}")
    void chooseVideo(String id, String topicId, String videoId);

    @Query("{'_id': ?0}")
    @Update("{'$pull': {'progress': {'topicId': {$nin: ?1}}}}")
    void removeTopicsNotIn(String id, List<String> topicIds);

    /** Does nothing if the topic is there already. */
    @Query("{'_id': ?0, 'progress.topicId': {$ne: ?1}}")
    @Update("{'$push': {'progress': ?2}}")
    void addTopic(String id, String topicId, ProgressEntry entry);
}

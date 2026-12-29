package com.example.skillmateai.content.repositories;

import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

import java.util.List;

public interface TopicRepository extends MongoRepository<TopicEntity, String> {
    
    List<TopicEntity> findByTagsContaining(String tag);
    List<TopicEntity> findByPrerequisitesContaining(String prerequisiteId);
    List<TopicEntity> findByNameContainingIgnoreCase(String name);

    @Query("{'_id': ?0}")
    @Update("{'$set': {'name': ?1}}")
    void rename(String id, String name);

    /** Removes everything but these topics from the prerequisites of these topics. */
    @Query("{'_id': {$in: ?0}, 'prerequisites': {$type: 'array'}}")
    @Update("{'$pull': {'prerequisites': {$nin: ?0}}}")
    void removeOtherPrerequisites(List<String> ids);

    /** Drops the description, which describes the old video in older topics. */
    @Query("{'_id': ?0}")
    @Update("{'$set': {'videoInfo': ?1, 'alternativeVideoIds': ?2, 'videoReason': ?3}, '$unset': {'description': ''}}")
    void replaceVideo(String id, VideoInfo video, List<String> alternativeVideoIds, String reason);
}

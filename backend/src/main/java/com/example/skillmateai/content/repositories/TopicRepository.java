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
    @Update("{'$set': {'videoInfo': ?1, 'alternativeVideoIds': ?2, 'description': ?3}}")
    void replaceVideo(String id, VideoInfo video, List<String> alternativeVideoIds, String description);
}

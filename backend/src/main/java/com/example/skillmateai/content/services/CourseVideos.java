package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.video.Videos;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.stream.Stream;

/** Goes through all topics, including older ones: has their videos watched, and replaced where none works. */
@Service
@RequiredArgsConstructor
public class CourseVideos {

    private final MongoTemplate mongo;
    private final Videos videos;
    private final VideoRepairs repairs;

    @Scheduled(initialDelayString = "${app.videos.sweep-interval:1h}", fixedDelayString = "${app.videos.sweep-interval:1h}")
    public void sweep() {
        try (Stream<TopicEntity> topics = mongo.stream(new Query(), TopicEntity.class)) {
            topics.forEach(topic -> {
                videos.registerUnchecked(topic.getAllVideoIds());
                repairs.queueIfNeeded(topic);
            });
        }
    }
}

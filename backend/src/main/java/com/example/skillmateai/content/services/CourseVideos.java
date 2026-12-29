package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.video.Videos;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Has the videos of all courses watched, including courses made before videos were watched. */
@Service
@RequiredArgsConstructor
public class CourseVideos {

    private final MongoTemplate mongo;
    private final Videos videos;

    @Scheduled(initialDelay = 1, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    public void register() {
        try (Stream<TopicEntity> topics = mongo.stream(new Query(), TopicEntity.class)) {
            topics.forEach(topic -> videos.registerUnchecked(topic.getAllVideoIds()));
        }
    }
}

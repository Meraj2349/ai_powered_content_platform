package com.example.skillmateai.content.services;

import com.example.skillmateai.content.dtos.RepairTask;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.content.entities.VideoRepair;
import com.example.skillmateai.content.repositories.CoursePathRepository;
import com.example.skillmateai.content.repositories.TopicRepository;
import com.example.skillmateai.video.Videos;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

/** Finds new videos for topics whose videos are all gone, without using up the searches that new courses need. */
@Service
public class VideoRepairs {

    private static final Duration CLAIM = Duration.ofMinutes(10);
    private static final Duration SOON = Duration.ofDays(2);
    private static final Duration RETRY = Duration.ofDays(30);
    private static final String DAYS = "content_videoRepairDay";
    /** YouTube counts searches per day in this time zone. */
    static final ZoneId QUOTA_ZONE = ZoneId.of("America/Los_Angeles");

    private final MongoTemplate mongo;
    private final TopicRepository topics;
    private final CoursePathRepository courses;
    private final Videos videos;
    private final Clock clock;
    private final int maxPerDay;

    VideoRepairs(MongoTemplate mongo, TopicRepository topics, CoursePathRepository courses, Videos videos, Clock clock,
                 @Value("${app.videos.max-repairs-per-day:10}") int maxPerDay) {
        this.mongo = mongo;
        this.topics = topics;
        this.courses = courses;
        this.videos = videos;
        this.clock = clock;
        this.maxPerDay = maxPerDay;
    }

    /** Queues the topic if none of its videos works. Does nothing if it is queued already. */
    void queueIfNeeded(TopicEntity topic) {
        if (isBroken(topic)) {
            mongo.upsert(byTopic(topic.getId()), new Update().setOnInsert("notBefore", clock.millis()), VideoRepair.class);
        }
    }

    /** Those of the topics that will get a video soon, unless none is found. */
    Set<String> searching(List<String> topicIds) {
        return mongo.find(query(where("_id").in(topicIds).and("notBefore").lte(in(SOON))), VideoRepair.class).stream()
                .map(VideoRepair::topicId).collect(Collectors.toSet());
    }

    public boolean hasDue() {
        return mongo.exists(due(), VideoRepair.class);
    }

    /** Hands out one topic. It becomes due again if no result arrives in time. */
    public Optional<RepairTask> claim() {
        while (true) {
            VideoRepair repair = mongo.findAndModify(due().with(Sort.by("notBefore")),
                    Update.update("notBefore", in(CLAIM)), VideoRepair.class);
            if (repair == null) {
                return Optional.empty();
            }
            Optional<RepairTask> task = topics.findById(repair.topicId()).filter(this::isBroken).flatMap(this::toTask);
            if (task.isEmpty()) {
                mongo.remove(repair); // the course was deleted or a video returned
            } else if (takeOneOfToday()) {
                return task;
            } else {
                long tomorrow = today().plusDays(1).atStartOfDay(QUOTA_ZONE).toInstant().toEpochMilli();
                mongo.updateFirst(byTopic(repair.topicId()), Update.update("notBefore", tomorrow), VideoRepair.class);
            }
        }
    }

    /** Saves the new videos, or puts the topic aside for a month if the video ID is null. */
    public void finish(String topicId, String videoId, String reason, List<String> alternatives) {
        if (videoId == null) {
            mongo.updateFirst(byTopic(topicId), Update.update("notBefore", in(RETRY)), VideoRepair.class);
            return;
        }
        if (!topics.existsById(topicId) || !mongo.exists(byTopic(topicId), VideoRepair.class)) {
            return; // deleted, or already saved
        }
        videos.registerPlayable(Stream.concat(Stream.of(videoId), alternatives.stream()).toList());
        topics.replaceVideo(topicId, VideoInfo.of(videoId), alternatives, reason);
        mongo.remove(byTopic(topicId), VideoRepair.class);
    }

    private boolean isBroken(TopicEntity topic) {
        List<String> ids = topic.getAllVideoIds();
        return videos.unavailable(ids).containsAll(ids);
    }

    private Optional<RepairTask> toTask(TopicEntity topic) {
        return courses.findByTopicsContaining(topic.getId()).stream().findFirst().map(course -> new RepairTask(
                topic.getId(), course.subjectOrTitle(), course.getTargetLevel(), topic.getName(), topic.getAllVideoIds()));
    }

    /** Counts atomically, so several workers together stay within the limit. */
    private boolean takeOneOfToday() {
        Query roomLeft = query(where("_id").is(today().toString()).and("count").lt(maxPerDay));
        Update increase = new Update().inc("count", 1);
        try {
            mongo.upsert(roomLeft, increase, DAYS);
            return true;
        } catch (DuplicateKeyException e) {
            // The day's record exists: either it is full, or another worker created it just now
            return mongo.updateFirst(roomLeft, increase, DAYS).getModifiedCount() == 1;
        }
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), QUOTA_ZONE);
    }

    private Query due() {
        return query(where("notBefore").lte(clock.millis()));
    }

    private static Query byTopic(String topicId) {
        return query(where("_id").is(topicId));
    }

    private long in(Duration duration) {
        return clock.instant().plus(duration).toEpochMilli();
    }
}

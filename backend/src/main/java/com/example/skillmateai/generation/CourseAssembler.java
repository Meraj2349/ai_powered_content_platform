package com.example.skillmateai.generation;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.content.services.CourseWriter;
import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.generation.domain.TopicResult;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.video.Videos;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;


@Component
@RequiredArgsConstructor
class CourseAssembler {

    private static final Set<String> COMMON_WORDS = Set.of("and", "the", "for", "with");
    private static final int MAX_TAGS = 5;

    private final UserRepository users;
    private final Videos videos;
    private final Clock clock;
    private final CourseWriter writer;

    /** Returns the course ID, or nothing if the user no longer exists. */
    Optional<String> assemble(GenerationJob job) {
        Optional<UserEntity> creator = users.findById(job.getUserId());
        if (creator.isEmpty()) {
            return Optional.empty();
        }
        List<TopicEntity> topics = topics(job);
        CoursePathEntity course = course(job, creator.get(), topics);
        videos.registerPlayable(topics.stream().flatMap(topic -> topic.getAllVideoIds().stream()).toList());
        return writer.save(course, topics) ? Optional.of(course.getId()) : Optional.empty();
    }

    private static List<TopicEntity> topics(GenerationJob job) {
        List<TopicEntity> topics = new ArrayList<>();
        for (int i = 0; i < job.getPlannedTopics().size(); i++) {
            TopicResult result = job.getResults().get(String.valueOf(i));
            if (!result.hasVideo()) {
                continue;
            }
            String name = job.getPlannedTopics().get(i);
            topics.add(TopicEntity.builder()
                    .id("topic-" + job.getId() + "-" + i)
                    .name(name)
                    .videoInfo(VideoInfo.of(result.videoId()))
                    .videoReason(result.reason())
                    .alternativeVideoIds(result.alternativeVideoIds())
                    .prerequisites(topics.isEmpty() ? List.of() : List.of(topics.getLast().getId()))
                    .tags(tags(name))
                    .build());
        }
        return topics;
    }

    private static List<String> tags(String topicName) {
        return Arrays.stream(topicName.toLowerCase().split("[^\\p{L}\\p{N}_]+"))
                .filter(word -> word.length() > 2 && !COMMON_WORDS.contains(word))
                .limit(MAX_TAGS)
                .toList();
    }

    private CoursePathEntity course(GenerationJob job, UserEntity creator, List<TopicEntity> topics) {
        return CoursePathEntity.builder()
                .id("course-" + job.getId())
                .creatorId(creator.getId())
                .createdBy(creator.getFirstName())
                .subject(job.getSubject())
                .title(job.getSubject() + CoursePathEntity.TITLE_SUFFIX)
                .description("A step-by-step learning path for mastering %s at %s level."
                        .formatted(job.getSubject(), job.getDifficulty()))
                .targetLevel(job.getDifficulty())
                .createdAt(clock.millis())
                .topics(topics.stream().map(TopicEntity::getId).toList())
                .reviews(new ArrayList<>())
                .build();
    }
}

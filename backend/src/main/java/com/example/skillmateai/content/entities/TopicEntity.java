package com.example.skillmateai.content.entities;

import com.example.skillmateai.video.domain.VideoId;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@Document(collection = "content_topic")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TopicEntity {
    
    @Id
    private String id;
    
    private String name;
    private String description;
    private VideoInfo videoInfo;
    private List<String> alternativeVideoIds; // used when the main video is gone or the learner prefers another
    private List<String> prerequisites; // could be list of topic IDs
    private Integer estimatedTimeMin;
    private List<String> tags;

    public static String describe(String name, String reasonForVideo) {
        return "Learn about " + name + " - " + reasonForVideo;
    }

    /** All videos for this topic, the main one first. */
    @JsonIgnore
    public List<String> getAllVideoIds() {
        Stream<String> main = Optional.ofNullable(videoInfo).flatMap(video -> VideoId.fromUrl(video.getYoutubeUrl())).stream();
        Stream<String> alternatives = alternativeVideoIds == null ? Stream.empty() : alternativeVideoIds.stream();
        return Stream.concat(main, alternatives).distinct().toList();
    }
}

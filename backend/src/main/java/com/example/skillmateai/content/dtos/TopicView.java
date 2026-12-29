package com.example.skillmateai.content.dtos;

import com.example.skillmateai.content.entities.TopicEntity;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.List;

/**
 * A topic as one learner sees it.
 *
 * @param videoId  the video to play, or null if none works any more
 * @param videoIds the videos to choose from
 * @param searching whether a video is being looked for
 */
public record TopicView(@JsonUnwrapped TopicEntity topic, String videoId, List<String> videoIds, boolean searching) {

    /** Shows the learner's choice if it still works, otherwise the first video that does. */
    public static TopicView of(TopicEntity topic, List<String> workingVideoIds, String chosenVideoId, boolean searching) {
        String first = workingVideoIds.isEmpty() ? null : workingVideoIds.getFirst();
        return new TopicView(topic, workingVideoIds.contains(chosenVideoId) ? chosenVideoId : first, workingVideoIds, first == null && searching);
    }
}

package com.example.skillmateai.generation.domain;

import java.util.List;

/** The video found for a topic and the runners-up, or no video ID if none was found. */
public record TopicResult(String videoId, String reason, List<String> alternativeVideoIds) {

    public TopicResult {
        alternativeVideoIds = alternativeVideoIds == null ? List.of() : alternativeVideoIds;
    }

    public boolean hasVideo() {
        return videoId != null;
    }
}

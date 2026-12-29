package com.example.skillmateai.generation.domain;

/** The video found for a topic, or no video ID if none was found. */
public record TopicResult(String videoId, String reason) {

    public boolean hasVideo() {
        return videoId != null;
    }
}

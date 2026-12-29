package com.example.skillmateai.content.dtos;

import java.util.List;

/**
 * A course's title and complete list of topics after the learner edited them.
 *
 * @param revision the course's revision the learner started from
 */
public record OutlineRequest(String title, int revision, List<TopicLine> topics) {

    /**
     * @param id       missing for a new topic
     * @param videoUrl the video of a new topic; if it is missing, one is searched for
     */
    public record TopicLine(String id, String name, String videoUrl) {}
}

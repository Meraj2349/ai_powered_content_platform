package com.example.skillmateai.content.dtos;

import java.util.List;

/** What the worker needs to find a new video for a topic. */
public record RepairTask(String topicId, String subject, String difficulty, String topic, List<String> excludedVideoIds) {}

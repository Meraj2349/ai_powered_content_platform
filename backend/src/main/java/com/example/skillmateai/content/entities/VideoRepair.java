package com.example.skillmateai.content.entities;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** A topic that needs a new video, and when to look for one. */
@Document(collection = "content_videoRepair")
public record VideoRepair(@Id String topicId, long notBefore) {}

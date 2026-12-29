package com.example.skillmateai.video.domain;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;

/** What YouTube answered to a search. Only IDs, because its other data may not be kept for long. */
@Document(collection = "content_videoSearch")
public record VideoSearch(@Id String query, List<String> videoIds, long foundAt) {}

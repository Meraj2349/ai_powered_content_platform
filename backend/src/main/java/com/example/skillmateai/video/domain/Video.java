package com.example.skillmateai.video.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** Whether a video used by a course can still be played. */
@Document(collection = "content_video")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Video {

    @Id
    private String id;
    private boolean available;
    /** Failed checks in a row. */
    private int failedChecks;
    @Indexed
    private long checkAfter;
}

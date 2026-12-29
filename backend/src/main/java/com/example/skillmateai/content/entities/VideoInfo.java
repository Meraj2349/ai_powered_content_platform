package com.example.skillmateai.content.entities;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class VideoInfo {
    
    private String youtubeUrl;
    private String title;
    private Integer startTime;
    private Integer endTime;

    /** The whole video. No title or length: YouTube limits how long its data may be stored. */
    public static VideoInfo of(String videoId) {
        return builder().youtubeUrl("https://www.youtube.com/watch?v=" + videoId).build();
    }
}

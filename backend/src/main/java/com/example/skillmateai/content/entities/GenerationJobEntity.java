package com.example.skillmateai.content.entities;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** State of a course generation request. Written by the AI analyzer, only read here. */
@Document(collection = "content_generationJob")
@Data
public class GenerationJobEntity {

    @Id
    private String id;

    @JsonIgnore
    private String userEmail;
    private String subject;
    private String difficulty;
    private String status; // PENDING, RUNNING, COMPLETED, FAILED
    private Integer completedTopics;
    private Integer totalTopics;
    private String coursePathId; // set once COMPLETED
    private String error; // set once FAILED
    private long createdAt;
    private long updatedAt;

    @JsonIgnore
    public boolean isFinished() {
        return "COMPLETED".equals(status) || "FAILED".equals(status);
    }
}

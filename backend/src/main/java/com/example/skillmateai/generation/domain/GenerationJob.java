package com.example.skillmateai.generation.domain;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A requested course and everything finished so far. It is one document on purpose:
 * MongoDB changes a single document all at once, which is what makes claims safe.
 */
@Document(collection = "content_generationJob")
@Data
public class GenerationJob {

    /** REVIEW: the topics are planned and the learner has to approve them. */
    public enum Status { PENDING, RUNNING, REVIEW, COMPLETED, FAILED, CANCELLED }

    @Id
    private String id;
    @Indexed
    private String userId;
    private String subject;
    private String difficulty;
    private Status status;

    /** Grows with every claim. Only the worker holding the current number may change the job. */
    private int attempt;
    /** Claims that count towards the limit; waiting for quota doesn't. */
    private int attemptsUsed;
    private long leaseExpiresAt;
    private long notBefore;
    private boolean waitingForQuota;

    private List<String> plannedTopics;
    /** Finished topics by their position in plannedTopics. */
    private Map<String, TopicResult> results = new HashMap<>();

    private String coursePathId; // set once COMPLETED
    private String error; // set once FAILED, shown to the user
    private long createdAt;
    private long updatedAt;
}

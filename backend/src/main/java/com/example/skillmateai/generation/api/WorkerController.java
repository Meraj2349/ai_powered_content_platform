package com.example.skillmateai.generation.api;

import com.example.skillmateai.generation.GenerationService;
import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.generation.domain.TopicResult;
import com.example.skillmateai.video.domain.VideoId;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

/** The worker's side of generation. The messages are described in contracts/README.md. */
@RestController
@RequestMapping("/internal/generation")
@RequiredArgsConstructor
public class WorkerController {

    private static final int MAX_TOPICS = 50;
    private static final int MAX_ALTERNATIVES = 4;
    private static final int MAX_TEXT = 300;

    private final GenerationService generation;

    record ClaimedJob(String jobId, int attempt, String subject, String difficulty,
                      List<String> topics, List<Integer> finishedTopics) {}

    record AttemptMessage(int attempt) {}

    record PlanMessage(int attempt, List<String> topics) {}

    record TopicMessage(int attempt, String videoId, String reason, List<String> alternativeVideoIds) {}

    record PostponeMessage(int attempt, Instant until) {}

    record FailMessage(int attempt, boolean temporary) {}

    @PostMapping("/claim")
    public ResponseEntity<ClaimedJob> claim() {
        return generation.claim().map(WorkerController::toMessage).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    private static ClaimedJob toMessage(GenerationJob job) {
        return new ClaimedJob(job.getId(), job.getAttempt(), job.getSubject(), job.getDifficulty(), job.getPlannedTopics(),
                job.getResults().keySet().stream().map(Integer::valueOf).sorted().toList());
    }

    @PostMapping("/{jobId}/plan")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void plan(@PathVariable String jobId, @RequestBody PlanMessage message) {
        List<String> topics = message.topics();
        require(topics != null && !topics.isEmpty() && topics.size() <= MAX_TOPICS
                && topics.stream().allMatch(topic -> topic != null && !topic.isBlank() && topic.length() <= MAX_TEXT));
        generation.plan(jobId, message.attempt(), topics);
    }

    @PostMapping("/{jobId}/topics/{position}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveTopic(@PathVariable String jobId, @PathVariable int position, @RequestBody TopicMessage message) {
        require(position >= 0);
        require(message.videoId() == null || (VideoId.isValid(message.videoId())
                && message.reason() != null && message.reason().length() <= MAX_TEXT));
        List<String> others = message.alternativeVideoIds(); // missing from older workers
        require(others == null || (others.size() <= MAX_ALTERNATIVES && others.stream().allMatch(VideoId::isValid)));
        generation.saveTopic(jobId, message.attempt(), position, new TopicResult(message.videoId(), message.reason(), others));
    }

    @PostMapping("/{jobId}/renew")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void renew(@PathVariable String jobId, @RequestBody AttemptMessage message) {
        generation.renew(jobId, message.attempt());
    }

    @PostMapping("/{jobId}/postpone")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void postpone(@PathVariable String jobId, @RequestBody PostponeMessage message) {
        require(message.until() != null);
        generation.postpone(jobId, message.attempt(), message.until());
    }

    @PostMapping("/{jobId}/fail")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void fail(@PathVariable String jobId, @RequestBody FailMessage message) {
        generation.fail(jobId, message.attempt(), message.temporary());
    }

    @PostMapping("/{jobId}/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@PathVariable String jobId, @RequestBody AttemptMessage message) {
        generation.complete(jobId, message.attempt());
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid message");
        }
    }
}

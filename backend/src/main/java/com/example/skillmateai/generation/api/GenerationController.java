package com.example.skillmateai.generation.api;

import com.example.skillmateai.content.utilities.CreateContentResponseUtil;
import com.example.skillmateai.generation.GenerationService;
import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.user.utilities.GetAuthenticatedUserUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Generation as the learner sees it: start a course, then ask how it is going. */
@RestController
@RequestMapping("/api/v1/content/course-path/generate")
@RequiredArgsConstructor
public class GenerationController {

    private static final List<String> DIFFICULTIES = List.of("beginner", "intermediate", "advanced");

    private final GenerationService generation;
    private final GetAuthenticatedUserUtil authenticatedUser;
    private final CreateContentResponseUtil responses;

    record GenerateRequest(String subject, String difficulty) {}

    /** What the web app may know about a job. */
    record JobView(String id, String subject, String difficulty, GenerationJob.Status status,
                   int completedTopics, int totalTopics, List<String> skippedTopics,
                   Long waitingUntil, String coursePathId, String error) {

        static JobView of(GenerationJob job) {
            List<String> topics = job.getPlannedTopics() == null ? List.of() : job.getPlannedTopics();
            List<String> skipped = IntStream.range(0, topics.size())
                    .filter(i -> job.getResults().containsKey("" + i) && !job.getResults().get("" + i).hasVideo())
                    .mapToObj(topics::get).toList();
            return new JobView(job.getId(), job.getSubject(), job.getDifficulty(), job.getStatus(),
                    job.getResults().size(), topics.size(), skipped,
                    job.isWaitingForQuota() ? job.getNotBefore() : null, job.getCoursePathId(), job.getError());
        }
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> generate(@RequestBody GenerateRequest request,
                                                        @RequestHeader(value = "Idempotency-Key", required = false) String requestKey) {
        ResponseEntity<Map<String, Object>> refusal = responses.validateUserVerification();
        if (refusal != null) {
            return refusal;
        }
        String subject = request.subject() == null ? "" : request.subject().trim();
        String difficulty = request.difficulty() == null ? "" : request.difficulty().trim().toLowerCase();
        require(!subject.isEmpty() && !difficulty.isEmpty(), "Subject and difficulty are required");
        require(subject.length() <= 200, "Subject must be at most 200 characters");
        require(DIFFICULTIES.contains(difficulty), "Difficulty must be beginner, intermediate or advanced");
        require(requestKey == null || requestKey.length() <= 100, "Idempotency-Key is too long");

        String jobId = generation.start(authenticatedUser.getAuthenticatedUser().getId(), subject, difficulty, requestKey);
        return ResponseEntity.accepted()
                .body(responses.withData(true, "Course path will be generated soon", "requestId", jobId));
    }

    @GetMapping("/status/{requestId}")
    public ResponseEntity<Map<String, Object>> status(@PathVariable String requestId) {
        ResponseEntity<Map<String, Object>> refusal = responses.validateUserVerification();
        if (refusal != null) {
            return refusal;
        }
        GenerationJob job = generation.getForUser(requestId, authenticatedUser.getAuthenticatedUser().getId());
        return ResponseEntity.ok(responses.withData(true, "Fetched generation status", "job", JobView.of(job)));
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }
}

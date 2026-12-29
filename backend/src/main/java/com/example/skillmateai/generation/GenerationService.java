package com.example.skillmateai.generation;

import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.generation.domain.GenerationJob.Status;
import com.example.skillmateai.generation.domain.TopicResult;
import com.example.skillmateai.generation.persistence.GenerationJobStore;
import com.example.skillmateai.content.services.VideoRepairs;
import com.example.skillmateai.content.utilities.TopicNames;
import com.example.skillmateai.video.Videos;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Everything learners and workers can do with generation jobs. */
@Service
public class GenerationService {

    private static final Duration DAY = Duration.ofDays(1);
    private static final int MAX_PLANS_PER_DAY = 10; // each uses the language model, even if it's cancelled
    private static final int MIN_PERCENT_WITH_VIDEO = 70;
    private static final String FAILED = "The course could not be generated. Please try again later.";
    private static final String TOO_FEW_VIDEOS =
            "Not enough suitable videos were found for this subject. Try describing it differently.";

    private final GenerationJobStore jobs;
    private final CourseAssembler assembler;
    private final WorkerWaker waker;
    private final Videos videos;
    private final VideoRepairs repairs;
    private final Clock clock;
    private final int maxCoursesPerDay;

    GenerationService(GenerationJobStore jobs, CourseAssembler assembler, WorkerWaker waker, Videos videos, VideoRepairs repairs, Clock clock,
                      @Value("${app.generation.max-courses-per-day:2}") int maxCoursesPerDay) {
        this.jobs = jobs;
        this.assembler = assembler;
        this.waker = waker;
        this.videos = videos;
        this.repairs = repairs;
        this.clock = clock;
        this.maxCoursesPerDay = maxCoursesPerDay;
    }

    /**
     * Queues a course and returns the job ID. Repeating a request with the same key returns the same
     * job, so a lost answer or a double click never starts a second course.
     */
    public String start(String userId, String subject, String difficulty, String requestKey) {
        String jobId = requestKey == null || requestKey.isBlank()
                ? UUID.randomUUID().toString()
                : UUID.nameUUIDFromBytes((userId + "\n" + requestKey).getBytes(StandardCharsets.UTF_8)).toString();
        if (jobs.find(jobId).isPresent()) {
            return jobId;
        }
        jobs.endAbandoned();
        if (jobs.hasActiveJob(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another course of yours is already being generated");
        }
        if (jobs.countPlansSince(userId, DAY) >= MAX_PLANS_PER_DAY) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "You can start %d times a day. Please try again later.".formatted(MAX_PLANS_PER_DAY));
        }
        if (jobs.countCoursesSince(userId, DAY) >= maxCoursesPerDay) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "You can generate %d courses a day. Please try again later.".formatted(maxCoursesPerDay));
        }
        jobs.create(jobId, userId, subject, difficulty); // false if the same request got here first
        waker.wake();
        return jobId;
    }

    /** Covers a worker that went to sleep before a job was postponed until now, lost its claim, or has videos to look after. */
    @Scheduled(initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    void wakeWorkerIfNeeded() {
        if (jobs.hasClaimable() || videos.hasDue() || repairs.hasDue()) {
            waker.wake();
        }
    }

    public GenerationJob getForUser(String jobId, String userId) {
        jobs.endAbandoned();
        // Someone else's job is reported as missing rather than forbidden
        return jobs.find(jobId).filter(job -> userId.equals(job.getUserId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation request not found"));
    }

    /** The user's unfinished job, for instance one started on another device. */
    public Optional<GenerationJob> findActive(String userId) {
        jobs.endAbandoned();
        return jobs.findActive(userId);
    }

    /** Starts the search for videos. Only the first approval counts. */
    public void approve(String jobId, String userId, List<String> topics) {
        GenerationJob job = getForUser(jobId, userId);
        List<String> approved = TopicNames.validated(topics, maxTopics(job));
        if (jobs.approve(jobId, approved)) {
            waker.wake();
        } else if (getForUser(jobId, userId).getStatus() == Status.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This course was cancelled");
        }
    }

    /** Only possible until the topics are approved, because after that it has cost video searches. */
    public void cancel(String jobId, String userId) {
        getForUser(jobId, userId);
        if (!jobs.cancel(jobId) && getForUser(jobId, userId).getStatus() != Status.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This course can't be cancelled any more");
        }
    }

    public static int maxTopics(GenerationJob job) {
        return TopicNames.maxFor(job.getDifficulty());
    }

    public void deleteForUser(String userId) {
        jobs.deleteByUserId(userId);
    }

    public Optional<GenerationJob> claim() {
        return jobs.claim();
    }

    public void plan(String jobId, int attempt, List<String> topics) {
        requireCurrent(jobs.plan(jobId, attempt, topics));
    }

    public void saveTopic(String jobId, int attempt, int position, TopicResult result) {
        requireCurrent(jobs.saveTopic(jobId, attempt, position, result));
    }

    public void renew(String jobId, int attempt) {
        requireCurrent(jobs.renew(jobId, attempt));
    }

    public void postpone(String jobId, int attempt, Instant until) {
        if (until.isAfter(clock.instant().plus(DAY).plusSeconds(3600))) { // a day can have 25 hours
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A job can be postponed by a day at most");
        }
        requireCurrent(jobs.postpone(jobId, attempt, until));
    }

    public void fail(String jobId, int attempt, boolean temporary) {
        requireCurrent(temporary ? jobs.retryLater(jobId, attempt, FAILED) : jobs.fail(jobId, attempt, FAILED));
    }

    public void complete(String jobId, int attempt) {
        GenerationJob job = jobs.find(jobId).orElse(null);
        if (job != null && job.getStatus() == Status.COMPLETED && job.getAttempt() == attempt) {
            return; // the worker didn't receive the first answer
        }
        requireCurrent(jobs.renew(jobId, attempt));
        job = jobs.find(jobId).orElseThrow(GenerationService::notCurrent);
        List<String> topics = job.getPlannedTopics();
        if (topics == null || job.getResults().size() < topics.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Some topics have no result yet");
        }
        long withVideo = job.getResults().values().stream().filter(TopicResult::hasVideo).count();
        if (withVideo * 100 < (long) topics.size() * MIN_PERCENT_WITH_VIDEO) {
            requireCurrent(jobs.fail(jobId, attempt, TOO_FEW_VIDEOS));
            return;
        }
        String courseId = assembler.assemble(job).orElseThrow(GenerationService::notCurrent);
        requireCurrent(jobs.complete(jobId, attempt, courseId));
    }

    private static void requireCurrent(boolean updated) {
        if (!updated) {
            throw notCurrent();
        }
    }

    private static ResponseStatusException notCurrent() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "This job is no longer yours");
    }
}

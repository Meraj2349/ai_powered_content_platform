package com.example.skillmateai.generation.persistence;

import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.generation.domain.GenerationJob.Status;
import com.example.skillmateai.generation.domain.TopicResult;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

/**
 * The generation queue. A worker claims a job for a limited time and must keep renewing the claim;
 * if it dies, the claim runs out and another attempt continues from the saved topics.
 *
 * <p>Updates by a worker return false if its claim is no longer the current one.
 */
@Repository
@RequiredArgsConstructor
public class GenerationJobStore {

    public static final Duration LEASE = Duration.ofMinutes(2);
    public static final int MAX_ATTEMPTS = 3;
    private static final Duration REVIEW_TIME = Duration.ofDays(7);
    private static final Duration RETRY_DELAY = Duration.ofMinutes(1);
    private static final String INTERRUPTED = "Course generation was interrupted. Please try again.";

    private final MongoTemplate mongo;
    private final Clock clock;

    /** Returns false if the ID is already in use. */
    public boolean create(String id, String userId, String subject, String difficulty) {
        GenerationJob job = new GenerationJob();
        job.setId(id);
        job.setUserId(userId);
        job.setSubject(subject);
        job.setDifficulty(difficulty);
        job.setStatus(Status.PENDING);
        job.setCreatedAt(clock.millis());
        job.setUpdatedAt(clock.millis());
        try {
            mongo.insert(job);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    public Optional<GenerationJob> find(String id) {
        return Optional.ofNullable(mongo.findById(id, GenerationJob.class));
    }

    public Optional<GenerationJob> claim() {
        endAbandoned();
        Update claim = touch().set("status", Status.RUNNING)
                .set("leaseExpiresAt", leaseEnd())
                .set("waitingForQuota", false)
                .inc("attempt", 1)
                .inc("attemptsUsed", 1);
        return Optional.ofNullable(mongo.findAndModify(claimable().with(Sort.by("createdAt")), claim,
                FindAndModifyOptions.options().returnNew(true), GenerationJob.class));
    }

    public boolean hasClaimable() {
        return mongo.exists(claimable(), GenerationJob.class);
    }

    private Query claimable() {
        long now = clock.millis();
        return query(new Criteria().orOperator(
                where("status").is(Status.PENDING).and("notBefore").lte(now),
                where("status").is(Status.RUNNING).and("leaseExpiresAt").lte(now).and("attemptsUsed").lt(MAX_ATTEMPTS)));
    }

    /** Ends jobs whose last allowed attempt stopped responding, and plans nobody approved. */
    public void endAbandoned() {
        mongo.updateMulti(query(where("status").is(Status.REVIEW)
                        .and("updatedAt").lte(clock.instant().minus(REVIEW_TIME).toEpochMilli())),
                touch().set("status", Status.CANCELLED), GenerationJob.class);
        mongo.updateMulti(query(where("status").is(Status.RUNNING)
                        .and("leaseExpiresAt").lte(clock.millis())
                        .and("attemptsUsed").gte(MAX_ATTEMPTS)),
                touch().set("status", Status.FAILED).set("error", INTERRUPTED), GenerationJob.class);
    }

    public boolean renew(String id, int attempt) {
        return update(held(id, attempt), touch().set("leaseExpiresAt", leaseEnd()));
    }

    /** Saves the topics and hands them to the learner, which ends the claim. Repeating it changes nothing. */
    public boolean plan(String id, int attempt, List<String> topics) {
        return update(held(id, attempt).and("plannedTopics").is(null),
                touch().set("plannedTopics", topics).set("status", Status.REVIEW))
                || mongo.exists(query(inReview(id).and("attempt").is(attempt)), GenerationJob.class);
    }

    /** Queues the job again with the topics the learner wants. Planning doesn't use up attempts for finding videos. */
    public boolean approve(String id, List<String> topics) {
        return update(inReview(id), touch().set("plannedTopics", topics)
                .set("status", Status.PENDING)
                .set("notBefore", 0L)
                .set("attemptsUsed", 0));
    }

    public boolean cancel(String id) {
        return update(inReview(id), touch().set("status", Status.CANCELLED));
    }

    public boolean saveTopic(String id, int attempt, int index, TopicResult result) {
        return update(held(id, attempt).and("plannedTopics." + index).exists(true),
                touch().set("results." + index, result).set("leaseExpiresAt", leaseEnd()));
    }

    /** Puts the job aside until there is quota again. */
    public boolean postpone(String id, int attempt, Instant until) {
        return update(held(id, attempt), touch().set("status", Status.PENDING)
                .set("notBefore", until.toEpochMilli())
                .set("waitingForQuota", true)
                .inc("attemptsUsed", -1));
    }

    /** Tries again shortly, or fails with the given message if that was the last attempt. */
    public boolean retryLater(String id, int attempt, String error) {
        return update(held(id, attempt).and("attemptsUsed").lt(MAX_ATTEMPTS),
                touch().set("status", Status.PENDING).set("notBefore", clock.instant().plus(RETRY_DELAY).toEpochMilli()))
                || fail(id, attempt, error);
    }

    public boolean fail(String id, int attempt, String error) {
        return update(held(id, attempt), touch().set("status", Status.FAILED).set("error", error));
    }

    public boolean complete(String id, int attempt, String coursePathId) {
        return update(held(id, attempt), touch().set("status", Status.COMPLETED).set("coursePathId", coursePathId));
    }

    public boolean hasActiveJob(String userId) {
        return mongo.exists(active(userId), GenerationJob.class);
    }

    /** The user's unfinished job, which may be waiting for approval. */
    public Optional<GenerationJob> findActive(String userId) {
        return Optional.ofNullable(mongo.findOne(active(userId).with(Sort.by(Sort.Direction.DESC, "createdAt")), GenerationJob.class));
    }

    private static Query active(String userId) {
        return query(where("userId").is(userId).and("status").in(Status.PENDING, Status.RUNNING, Status.REVIEW));
    }

    /** Courses the user started within the period, not counting failed and cancelled ones. */
    public long countCoursesSince(String userId, Duration period) {
        return mongo.count(query(startedSince(userId, period).and("status").nin(Status.FAILED, Status.CANCELLED)), GenerationJob.class);
    }

    /** Everything the user started within the period, however it ended. */
    public long countPlansSince(String userId, Duration period) {
        return mongo.count(query(startedSince(userId, period)), GenerationJob.class);
    }

    private Criteria startedSince(String userId, Duration period) {
        return where("userId").is(userId).and("createdAt").gt(clock.instant().minus(period).toEpochMilli());
    }

    public void deleteByUserId(String userId) {
        mongo.remove(query(where("userId").is(userId)), GenerationJob.class);
    }

    private static Criteria held(String id, int attempt) {
        return where("_id").is(id).and("status").is(Status.RUNNING).and("attempt").is(attempt);
    }

    private static Criteria inReview(String id) {
        return where("_id").is(id).and("status").is(Status.REVIEW);
    }

    private boolean update(Criteria criteria, Update update) {
        return mongo.updateFirst(query(criteria), update, GenerationJob.class).getMatchedCount() == 1;
    }

    private Update touch() {
        return new Update().set("updatedAt", clock.millis());
    }

    private long leaseEnd() {
        return clock.instant().plus(LEASE).toEpochMilli();
    }
}

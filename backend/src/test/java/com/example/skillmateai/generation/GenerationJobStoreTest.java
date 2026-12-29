package com.example.skillmateai.generation;

import com.example.skillmateai.MutableClock;
import com.example.skillmateai.generation.domain.GenerationJob;
import com.example.skillmateai.generation.domain.TopicResult;
import com.example.skillmateai.generation.persistence.GenerationJobStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static com.example.skillmateai.generation.persistence.GenerationJobStore.LEASE;
import static com.example.skillmateai.generation.persistence.GenerationJobStore.MAX_ATTEMPTS;
import static org.assertj.core.api.Assertions.assertThat;

@DataMongoTest
@ActiveProfiles("test")
class GenerationJobStoreTest {

    private static final TopicResult VIDEO = new TopicResult("aaaaaaaaaaa", "Clear", List.of("bbbbbbbbbbb"));
    private static final Duration EXPIRED = LEASE.plusSeconds(1);

    @Autowired MongoTemplate mongo;
    private final MutableClock clock = new MutableClock();
    private GenerationJobStore store;

    @BeforeEach
    void setUp() {
        mongo.remove(new Query(), GenerationJob.class);
        store = new GenerationJobStore(mongo, clock);
    }

    private void create(String id) {
        assertThat(store.create(id, "u1", "Python", "beginner")).isTrue();
    }

    private GenerationJob claim() {
        return store.claim().orElseThrow();
    }

    /** Plans the topics, has the learner approve them and claims the job again. Returns the new attempt. */
    private int claimApproved(String id, String... topics) {
        assertThat(store.plan(id, claim().getAttempt(), List.of(topics))).isTrue();
        assertThat(store.approve(id, List.of(topics))).isTrue();
        return claim().getAttempt();
    }

    private GenerationJob job(String id) {
        return store.find(id).orElseThrow();
    }

    @Test
    void anIdCanBeUsedOnlyOnce() {
        create("j1");
        claim();
        assertThat(store.create("j1", "u1", "Python", "beginner")).isFalse();
        assertThat(job("j1").getStatus()).isEqualTo(GenerationJob.Status.RUNNING);
    }

    @Test
    void workersRacingForOneJobGetItOnce() throws Exception {
        create("j1");
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            List<Callable<Optional<GenerationJob>>> claims = IntStream.range(0, 32)
                    .<Callable<Optional<GenerationJob>>>mapToObj(i -> store::claim).toList();
            long won = pool.invokeAll(claims).stream().filter(f -> f.resultNow().isPresent()).count();
            assertThat(won).isEqualTo(1);
        }
    }

    @Test
    void oldestJobIsClaimedFirst() {
        create("j1");
        clock.advance(Duration.ofSeconds(1));
        create("j2");
        assertThat(claim().getId()).isEqualTo("j1");
        assertThat(claim().getId()).isEqualTo("j2");
        assertThat(store.claim()).isEmpty();
    }

    @Test
    void expiredClaimIsRetakenWithTheSavedWork() {
        create("j1");
        int first = claimApproved("j1", "One", "Two");
        assertThat(store.saveTopic("j1", first, 0, VIDEO)).isTrue();
        assertThat(store.claim()).isEmpty();

        clock.advance(EXPIRED);
        GenerationJob retaken = claim();
        assertThat(retaken.getAttempt()).isGreaterThan(first);
        assertThat(retaken.getPlannedTopics()).containsExactly("One", "Two");
        assertThat(retaken.getResults()).containsOnlyKeys("0");
    }

    @Test
    void workingKeepsTheClaimAlive() {
        create("j1");
        int attempt = claimApproved("j1", "One");
        clock.advance(LEASE.minusSeconds(1));
        assertThat(store.renew("j1", attempt)).isTrue();
        clock.advance(LEASE.minusSeconds(1));
        assertThat(store.saveTopic("j1", attempt, 0, VIDEO)).isTrue();
        clock.advance(LEASE.minusSeconds(1));
        assertThat(store.claim()).isEmpty();
    }

    @Test
    void anOldAttemptCannotChangeAnything() {
        create("j1");
        int old = claim().getAttempt();
        clock.advance(EXPIRED);
        claimApproved("j1", "One");
        GenerationJob before = job("j1");

        assertThat(store.plan("j1", old, List.of("Other"))).isFalse();
        assertThat(store.saveTopic("j1", old, 0, VIDEO)).isFalse();
        assertThat(store.renew("j1", old)).isFalse();
        assertThat(store.postpone("j1", old, clock.instant())).isFalse();
        assertThat(store.fail("j1", old, "x")).isFalse();
        assertThat(store.retryLater("j1", old, "x")).isFalse();
        assertThat(store.complete("j1", old, "c1")).isFalse();
        assertThat(job("j1")).isEqualTo(before);
    }

    @Test
    void repeatedTopicIsStoredOnceAndUnknownTopicsAreRejected() {
        create("j1");
        assertThat(store.saveTopic("j1", claim().getAttempt(), 0, VIDEO)).isFalse(); // nothing planned yet
        clock.advance(EXPIRED);
        int attempt = claimApproved("j1", "One", "Two");
        store.saveTopic("j1", attempt, 1, VIDEO);
        store.saveTopic("j1", attempt, 1, VIDEO);
        assertThat(store.saveTopic("j1", attempt, 2, VIDEO)).isFalse();
        assertThat(job("j1").getResults()).containsOnlyKeys("1");
    }

    @Test
    void aSavedPlanIsNeverReplaced() {
        create("j1");
        int attempt = claim().getAttempt();
        store.plan("j1", attempt, List.of("One"));
        store.plan("j1", attempt, List.of("Other"));
        assertThat(job("j1").getPlannedTopics()).containsExactly("One");
    }

    @Test
    void lastAbandonedAttemptFailsTheJob() {
        create("j1");
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            claim();
            clock.advance(EXPIRED);
        }
        assertThat(store.claim()).isEmpty();
        assertThat(job("j1").getStatus()).isEqualTo(GenerationJob.Status.FAILED);
        assertThat(job("j1").getError()).isNotBlank();
    }

    @Test
    void temporaryFailuresAreRetriedUntilAttemptsRunOut() {
        create("j1");
        for (int i = 1; i < MAX_ATTEMPTS; i++) {
            assertThat(store.retryLater("j1", claim().getAttempt(), "Sorry")).isTrue();
            assertThat(store.claim()).isEmpty(); // not immediately
            clock.advance(Duration.ofMinutes(5));
        }
        store.retryLater("j1", claim().getAttempt(), "Sorry");
        assertThat(job("j1").getStatus()).isEqualTo(GenerationJob.Status.FAILED);
        assertThat(job("j1").getError()).isEqualTo("Sorry");
    }

    @Test
    void waitingForQuotaDoesNotUseUpAttemptsOrReuseAttemptNumbers() {
        create("j1");
        int previous = 0;
        for (int day = 0; day < MAX_ATTEMPTS + 2; day++) {
            GenerationJob job = claim();
            assertThat(job.getAttempt()).isGreaterThan(previous);
            assertThat(job.isWaitingForQuota()).isFalse();
            previous = job.getAttempt();
            assertThat(store.postpone("j1", previous, clock.instant().plus(Duration.ofHours(20)))).isTrue();
            assertThat(job("j1").isWaitingForQuota()).isTrue();
            assertThat(store.claim()).isEmpty();
            clock.advance(Duration.ofHours(20));
        }
        assertThat(claim().getId()).isEqualTo("j1");
    }

    @Test
    void finishedJobsAreNeverClaimed() {
        create("done");
        store.complete("done", claim().getAttempt(), "c1");
        create("failed");
        store.fail("failed", claim().getAttempt(), "Sorry");
        clock.advance(Duration.ofDays(1));
        assertThat(store.claim()).isEmpty();
        assertThat(job("done").getCoursePathId()).isEqualTo("c1");
    }

    @Test
    void jobsAreCountedPerUserForLimits() {
        create("j1");
        store.create("other", "u2", "Python", "beginner");
        assertThat(store.hasActiveJob("u1")).isTrue();
        store.fail("j1", claim().getAttempt(), "Sorry");
        assertThat(store.hasActiveJob("u1")).isFalse();
        assertThat(store.countCoursesSince("u1", Duration.ofDays(1))).isZero(); // failures don't count

        create("j2");
        assertThat(store.countCoursesSince("u1", Duration.ofDays(1))).isEqualTo(1);
        clock.advance(Duration.ofDays(2));
        assertThat(store.countCoursesSince("u1", Duration.ofDays(1))).isZero();
    }

    @Test
    void knowsWhetherThereIsWorkForASleepingWorker() {
        assertThat(store.hasClaimable()).isFalse();
        create("j1");
        assertThat(store.hasClaimable()).isTrue();
        int attempt = claim().getAttempt();
        assertThat(store.hasClaimable()).isFalse();
        store.postpone("j1", attempt, clock.instant().plus(Duration.ofHours(1)));
        assertThat(store.hasClaimable()).isFalse();
        clock.advance(Duration.ofHours(1));
        assertThat(store.hasClaimable()).isTrue();
        claim();
        clock.advance(EXPIRED);
        assertThat(store.hasClaimable()).isTrue();
    }

    private void planned(String id) {
        create(id);
        store.plan(id, claim().getAttempt(), List.of("One", "Two"));
    }

    @Test
    void aPlannedJobWaitsForTheLearnerWithoutHoldingAWorker() {
        planned("j1");
        assertThat(job("j1").getStatus()).isEqualTo(GenerationJob.Status.REVIEW);
        clock.advance(Duration.ofDays(6));
        assertThat(store.claim()).isEmpty();
        assertThat(store.hasClaimable()).isFalse();
        assertThat(store.hasActiveJob("u1")).isTrue();
        assertThat(store.saveTopic("j1", 1, 0, VIDEO)).isFalse(); // a worker from before reviews existed
    }

    @Test
    void theApprovedTopicsAreTheOnesWorkedOnWithAllAttemptsLeft() {
        planned("j1");
        assertThat(store.approve("j1", List.of("Two", "Three"))).isTrue();
        int previous = 1;
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            GenerationJob claimed = claim();
            assertThat(claimed.getPlannedTopics()).containsExactly("Two", "Three");
            assertThat(claimed.getAttempt()).isGreaterThan(previous);
            previous = claimed.getAttempt();
            clock.advance(EXPIRED);
        }
    }

    @Test
    void onlyAWaitingPlanCanBeApprovedOrCancelled() {
        create("j1");
        assertThat(store.approve("j1", List.of("One"))).isFalse();
        assertThat(store.cancel("j1")).isFalse();
        store.plan("j1", claim().getAttempt(), List.of("One"));
        store.approve("j1", List.of("One"));
        assertThat(store.approve("j1", List.of("Other"))).isFalse();
        assertThat(store.cancel("j1")).isFalse();
        assertThat(claim().getPlannedTopics()).containsExactly("One");
    }

    @Test
    void aCancelledJobIsOverAndFreesTheLearner() {
        planned("j1");
        assertThat(store.cancel("j1")).isTrue();
        assertThat(store.approve("j1", List.of("One"))).isFalse();
        assertThat(store.claim()).isEmpty();
        assertThat(store.hasActiveJob("u1")).isFalse();
        assertThat(store.countCoursesSince("u1", Duration.ofDays(1))).isZero();
        assertThat(store.countPlansSince("u1", Duration.ofDays(1))).isEqualTo(1);
    }

    @Test
    void aPlanLeftAloneForAWeekIsCancelled() {
        planned("j1");
        clock.advance(Duration.ofDays(7).minusSeconds(1));
        store.endAbandoned();
        assertThat(job("j1").getStatus()).isEqualTo(GenerationJob.Status.REVIEW);
        clock.advance(Duration.ofSeconds(2));
        store.endAbandoned();
        assertThat(job("j1").getStatus()).isEqualTo(GenerationJob.Status.CANCELLED);
    }

    @Test
    void findsTheLearnersUnfinishedJob() {
        assertThat(store.findActive("u1")).isEmpty();
        planned("j1");
        store.create("other", "u2", "Python", "beginner");
        assertThat(store.findActive("u1").orElseThrow().getId()).isEqualTo("j1");
        store.cancel("j1");
        assertThat(store.findActive("u1")).isEmpty();
    }

    @Test
    void aJobPlannedBeforeReviewsExistedJustContinues() {
        create("j1");
        claim();
        GenerationJob old = job("j1");
        old.setPlannedTopics(List.of("One", "Two"));
        mongo.save(old);
        assertThat(store.saveTopic("j1", old.getAttempt(), 0, VIDEO)).isTrue();
        clock.advance(EXPIRED);
        assertThat(claim().getResults()).containsOnlyKeys("0");
    }
}

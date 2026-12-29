package com.example.skillmateai.video;

import com.example.skillmateai.MutableClock;
import com.example.skillmateai.video.domain.Video;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@DataMongoTest
@ActiveProfiles("test")
class VideosTest {

    private static final String A = "aaaaaaaaaaa", B = "bbbbbbbbbbb";
    private static final Duration WEEK = Duration.ofDays(7), DAY = Duration.ofDays(1);

    @Autowired MongoTemplate mongo;
    private final MutableClock clock = new MutableClock();
    private Videos videos;

    @BeforeEach
    void setUp() {
        mongo.remove(new Query(), Video.class);
        videos = new Videos(mongo, clock, WEEK, DAY);
    }

    private void check(Set<String> playable) {
        List<String> claimed = videos.claimDue();
        assertThat(claimed).isNotEmpty();
        videos.saveCheck(claimed, playable);
    }

    @Test
    void playableVideosAreCheckedWeekly() {
        videos.registerPlayable(List.of(A));
        assertThat(videos.claimDue()).isEmpty();
        clock.advance(WEEK);
        assertThat(videos.hasDue()).isTrue();
        check(Set.of(A));
        assertThat(videos.hasDue()).isFalse();
        clock.advance(WEEK);
        assertThat(videos.claimDue()).containsExactly(A);
    }

    @Test
    void videosOfUnknownStateAreCheckedRightAway() {
        videos.registerUnchecked(List.of(A));
        assertThat(videos.claimDue()).containsExactly(A);
    }

    @Test
    void registeringAgainChangesNothing() {
        videos.registerPlayable(List.of(A));
        videos.registerUnchecked(List.of(A, B));
        videos.registerUnchecked(List.of());
        assertThat(videos.claimDue()).containsExactly(B);
    }

    @Test
    void aVideoIsGoneOnlyAfterTwoFailedChecksADayApart() {
        videos.registerUnchecked(List.of(A));
        check(Set.of());
        assertThat(videos.unavailable(List.of(A))).isEmpty();
        assertThat(videos.claimDue()).isEmpty();
        clock.advance(DAY);
        check(Set.of());
        assertThat(videos.unavailable(List.of(A, B))).containsExactly(A);
    }

    @Test
    void reportingACheckTwiceCountsOnce() {
        videos.registerUnchecked(List.of(A));
        List<String> claimed = videos.claimDue();
        videos.saveCheck(claimed, Set.of());
        videos.saveCheck(claimed, Set.of());
        assertThat(videos.unavailable(List.of(A))).isEmpty();
    }

    @Test
    void aSuccessfulCheckInBetweenStartsTheCountAnew() {
        videos.registerUnchecked(List.of(A));
        check(Set.of());
        clock.advance(DAY);
        check(Set.of(A));
        clock.advance(WEEK);
        check(Set.of());
        assertThat(videos.unavailable(List.of(A))).isEmpty();
    }

    @Test
    void aVideoThatReturnsIsAvailableAgain() {
        videos.registerUnchecked(List.of(A));
        check(Set.of());
        clock.advance(DAY);
        check(Set.of());
        assertThat(videos.claimDue()).isEmpty();
        clock.advance(WEEK);
        check(Set.of(A));
        assertThat(videos.unavailable(List.of(A))).isEmpty();
    }

    @Test
    void aVideoFoundPlayableInANewSearchIsAvailableAgain() {
        videos.registerUnchecked(List.of(A));
        check(Set.of());
        clock.advance(DAY);
        check(Set.of());
        videos.registerPlayable(List.of(A));
        assertThat(videos.unavailable(List.of(A))).isEmpty();
    }

    @Test
    void theBatchOfAStoppedWorkerCanBeClaimedAgain() {
        videos.registerUnchecked(List.of(A));
        videos.claimDue();
        assertThat(videos.claimDue()).isEmpty();
        clock.advance(Videos.CLAIM);
        assertThat(videos.claimDue()).containsExactly(A);
    }

    @Test
    void workersGetDifferentBatchesOfAtMost50() throws Exception {
        videos.registerUnchecked(IntStream.range(0, 120).mapToObj("video%06d"::formatted).toList());
        List<String> all = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(3)) {
            Callable<List<String>> claim = videos::claimDue;
            for (var batch : pool.invokeAll(List.of(claim, claim, claim))) {
                assertThat(batch.get()).hasSizeLessThanOrEqualTo(50);
                all.addAll(batch.get());
            }
        }
        assertThat(all).hasSize(120).doesNotHaveDuplicates();
    }
}

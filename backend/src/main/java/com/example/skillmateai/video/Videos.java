package com.example.skillmateai.video;

import com.example.skillmateai.video.domain.Video;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

/** Knows which videos of the courses can still be played, and when to check them again. */
@Service
public class Videos {

    /** How long a worker has to report on the videos it claimed. */
    static final Duration CLAIM = Duration.ofMinutes(10);
    private static final int BATCH = 50; // what YouTube accepts in one request

    private final MongoTemplate mongo;
    private final Clock clock;
    private final Duration checkInterval;
    private final Duration recheckInterval;

    public Videos(MongoTemplate mongo, Clock clock,
                  @Value("${app.videos.check-interval:7d}") Duration checkInterval,
                  @Value("${app.videos.recheck-interval:1d}") Duration recheckInterval) {
        this.mongo = mongo;
        this.clock = clock;
        this.checkInterval = checkInterval;
        this.recheckInterval = recheckInterval;
    }

    /** Those of the videos that are known to be gone. */
    public Set<String> unavailable(Collection<String> ids) {
        return mongo.find(query(where("_id").in(ids).and("available").is(false)), Video.class)
                .stream().map(Video::getId).collect(Collectors.toSet());
    }

    /** Watches videos that YouTube just returned, which proves that they work. */
    public void registerPlayable(Collection<String> ids) {
        upsert(ids, new Update().set("available", true).set("failedChecks", 0).set("checkAfter", in(checkInterval)));
    }

    /** Watches videos that may be gone already. Those already known are left alone. */
    public void registerUnchecked(Collection<String> ids) {
        upsert(ids, new Update().setOnInsert("available", true).setOnInsert("failedChecks", 0)
                .setOnInsert("checkAfter", clock.millis()));
    }

    private void upsert(Collection<String> ids, Update update) {
        if (ids.isEmpty()) {
            return;
        }
        BulkOperations bulk = mongo.bulkOps(BulkOperations.BulkMode.UNORDERED, Video.class);
        ids.forEach(id -> bulk.upsert(query(where("_id").is(id)), update));
        bulk.execute();
    }

    public boolean hasDue() {
        return mongo.exists(due(), Video.class);
    }

    /** Hands out videos to check. They become due again if no result arrives in time. */
    public List<String> claimDue() {
        List<String> claimed = new ArrayList<>();
        while (claimed.size() < BATCH) {
            Video video = mongo.findAndModify(due().with(Sort.by("checkAfter")), Update.update("checkAfter", in(CLAIM)), Video.class);
            if (video == null) {
                break;
            }
            claimed.add(video.getId());
        }
        return claimed;
    }

    /** One failed check may be a glitch at YouTube, so a video counts as gone only after a second one. */
    public void saveCheck(Collection<String> checked, Set<String> playable) {
        List<String> failed = checked.stream().filter(id -> !playable.contains(id)).toList();
        mongo.updateMulti(query(where("_id").in(playable)), new Update()
                .set("available", true).set("failedChecks", 0).set("checkAfter", in(checkInterval)), Video.class);
        mongo.updateMulti(query(claimed(failed).and("failedChecks").gte(1)), new Update()
                .set("available", false).set("checkAfter", in(checkInterval)), Video.class);
        mongo.updateMulti(query(claimed(failed).and("failedChecks").is(0)), new Update()
                .set("failedChecks", 1).set("checkAfter", in(recheckInterval)), Video.class);
    }

    /** Saving a result moves the next check out of this range, so a repeated report isn't counted again. */
    private Criteria claimed(List<String> ids) {
        return where("_id").in(ids).and("checkAfter").lte(in(CLAIM));
    }

    private Query due() {
        return query(where("checkAfter").lte(clock.millis()));
    }

    private long in(Duration duration) {
        return clock.instant().plus(duration).toEpochMilli();
    }
}

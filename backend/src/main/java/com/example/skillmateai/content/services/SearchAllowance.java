package com.example.skillmateai.content.services;

import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

/** Limits how many topics a learner can have videos searched for in a day, because searches are scarce. */
@Component
public class SearchAllowance {

    private static final String COLLECTION = "content_searchAllowance";

    private final MongoTemplate mongo;
    private final Clock clock;
    private final int maxPerDay;

    SearchAllowance(MongoTemplate mongo, Clock clock, @Value("${app.videos.max-added-topics-per-day:5}") int maxPerDay) {
        this.mongo = mongo;
        this.clock = clock;
        this.maxPerDay = maxPerDay;
    }

    public int maxPerDay() {
        return maxPerDay;
    }

    /** Uses up one search for each topic, or none at all if there aren't enough left. A topic is never counted twice. */
    boolean take(String userId, List<String> topicIds) {
        if (topicIds.isEmpty()) {
            return true;
        }
        String today = LocalDate.ofInstant(clock.instant(), VideoRepairs.QUOTA_ZONE).toString();
        startDay(userId, today);
        Query record = query(where("_id").is(userId).and("day").is(today));
        List<String> before = topicIds(mongo.findAndModify(record, new Update().addToSet("topicIds").each(topicIds),
                FindAndModifyOptions.options().returnNew(false), Document.class, COLLECTION));
        List<String> added = new ArrayList<>(topicIds);
        added.removeAll(before);
        if (before.size() + added.size() <= maxPerDay || added.isEmpty()) {
            return true;
        }
        mongo.updateFirst(record, new Update().pullAll("topicIds", added.toArray()), COLLECTION);
        return false;
    }

    void deleteFor(String userId) {
        mongo.remove(query(where("_id").is(userId)), COLLECTION);
    }

    private void startDay(String userId, String today) {
        try {
            mongo.upsert(query(where("_id").is(userId).and("day").ne(today)),
                    new Update().set("day", today).set("topicIds", List.of()), COLLECTION);
        } catch (DuplicateKeyException e) {
            // Already started
        }
    }

    private static List<String> topicIds(Document record) {
        return record == null ? List.of() : record.getList("topicIds", String.class);
    }
}

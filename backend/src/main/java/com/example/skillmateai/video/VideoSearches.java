package com.example.skillmateai.video;

import com.example.skillmateai.video.domain.VideoSearch;
import com.example.skillmateai.video.persistence.VideoSearchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Remembers YouTube searches, because only about 100 a day are allowed. */
@Service
@RequiredArgsConstructor
public class VideoSearches {

    /** YouTube allows keeping its data for 30 days. */
    private static final Duration LIFETIME = Duration.ofDays(29);

    private final VideoSearchRepository searches;
    private final Clock clock;

    /** The videos found by an earlier search, best match first. Empty if there was none. */
    public List<String> find(String query) {
        return searches.findById(normalize(query)).filter(search -> search.foundAt() > oldestAllowed())
                .map(VideoSearch::videoIds).orElse(List.of());
    }

    public void save(String query, List<String> videoIds) {
        searches.save(new VideoSearch(normalize(query), videoIds, clock.millis()));
    }

    @Scheduled(initialDelay = 1, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    void deleteExpired() {
        searches.deleteByFoundAtLessThanEqual(oldestAllowed());
    }

    private long oldestAllowed() {
        return clock.instant().minus(LIFETIME).toEpochMilli();
    }

    private static String normalize(String query) {
        return query.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}

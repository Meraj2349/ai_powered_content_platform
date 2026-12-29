package com.example.skillmateai.video.api;

import com.example.skillmateai.video.VideoSearches;
import com.example.skillmateai.video.domain.VideoId;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** The worker's questions about videos. The messages are described in contracts/README.md. */
@RestController
@RequestMapping("/internal/videos")
@RequiredArgsConstructor
public class VideoWorkerController {

    private static final int MAX_VIDEOS = 50;
    private static final int MAX_QUERY = 600; // a subject and a topic

    private final VideoSearches searches;

    record SavedSearch(List<String> videoIds) {}

    record SearchMessage(String query, List<String> videoIds) {}

    @GetMapping("/searches")
    public SavedSearch findSearch(@RequestParam String query) {
        return new SavedSearch(searches.find(query));
    }

    @PostMapping("/searches")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveSearch(@RequestBody SearchMessage message) {
        require(message.query() != null && !message.query().isBlank() && message.query().length() <= MAX_QUERY);
        requireVideos(message.videoIds());
        searches.save(message.query(), message.videoIds());
    }

    private static void requireVideos(List<String> videoIds) {
        require(videoIds != null && !videoIds.isEmpty() && videoIds.size() <= MAX_VIDEOS
                && videoIds.stream().allMatch(VideoId::isValid));
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid message");
        }
    }
}

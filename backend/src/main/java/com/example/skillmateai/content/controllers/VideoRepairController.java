package com.example.skillmateai.content.controllers;

import com.example.skillmateai.content.dtos.RepairTask;
import com.example.skillmateai.content.services.VideoRepairs;
import com.example.skillmateai.video.domain.VideoId;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Hands topics that need a new video to the worker. The messages are described in contracts/README.md. */
@RestController
@RequestMapping("/internal/videos/repairs")
@RequiredArgsConstructor
public class VideoRepairController {

    private static final int MAX_REASON = 300;
    private static final int MAX_ALTERNATIVES = 4;

    private final VideoRepairs repairs;

    record RepairMessage(String videoId, String reason, List<String> alternativeVideoIds) {}

    @PostMapping("/claim")
    public ResponseEntity<RepairTask> claim() {
        return repairs.claim().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{topicId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void finish(@PathVariable String topicId, @RequestBody RepairMessage message) {
        List<String> others = message.alternativeVideoIds();
        boolean valid = message.videoId() == null || (VideoId.isValid(message.videoId())
                && message.reason() != null && message.reason().length() <= MAX_REASON
                && others != null && others.size() <= MAX_ALTERNATIVES && others.stream().allMatch(VideoId::isValid));
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid message");
        }
        repairs.finish(topicId, message.videoId(), message.reason(), others);
    }
}

package com.example.skillmateai.video;

import com.example.skillmateai.video.domain.Video;
import com.example.skillmateai.video.persistence.VideoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/** Knows which videos can still be played. */
@Service
@RequiredArgsConstructor
public class Videos {

    private final VideoRepository videos;

    /** Those of the videos that are known to be gone. */
    public Set<String> unavailable(Collection<String> ids) {
        return videos.findByIdInAndAvailableIsFalse(ids).stream().map(Video::getId).collect(Collectors.toSet());
    }
}

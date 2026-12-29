package com.example.skillmateai.video.persistence;

import com.example.skillmateai.video.domain.Video;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface VideoRepository extends MongoRepository<Video, String> {

    List<Video> findByIdInAndAvailableIsFalse(Collection<String> ids);
}

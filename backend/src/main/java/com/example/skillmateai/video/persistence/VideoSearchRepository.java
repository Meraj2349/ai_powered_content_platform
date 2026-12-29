package com.example.skillmateai.video.persistence;

import com.example.skillmateai.video.domain.VideoSearch;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface VideoSearchRepository extends MongoRepository<VideoSearch, String> {

    void deleteByFoundAtLessThanEqual(long time);
}

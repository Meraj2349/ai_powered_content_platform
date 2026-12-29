package com.example.skillmateai.content.repositories;

import com.example.skillmateai.content.entities.GenerationJobEntity;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface GenerationJobRepository extends MongoRepository<GenerationJobEntity, String> {
}

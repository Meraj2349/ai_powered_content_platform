package com.example.skillmateai.user.repositories;


import com.example.skillmateai.user.entities.UserEntity;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

import java.util.Optional;

public interface UserRepository extends MongoRepository<UserEntity, String> {
    Optional<UserEntity> findByEmail(String email);

    // Changes to single fields. Saving a whole user would undo whatever another request changed meanwhile.
    // Each returns how many users changed: 0 can also mean the value was already there.

    @Query("{'_id': ?0}")
    @Update("{'$set': {'firstName': ?1, 'lastName': ?2}}")
    long updateName(String id, String firstName, String lastName);

    @Query("{'_id': ?0}")
    @Update("{'$set': {'password': ?1}}")
    long updatePassword(String id, String encodedPassword);

    @Query("{'_id': ?0}")
    @Update("{'$addToSet': {'enrolledCoursePaths': ?1}}")
    long addEnrolledCourse(String id, String coursePathId);

    /** Creators are enrolled in their own courses. */
    @Query("{'_id': ?0}")
    @Update("{'$addToSet': {'createdCoursePaths': ?1, 'enrolledCoursePaths': ?1}}")
    long addCreatedCourse(String id, String coursePathId);

    @Query("{'$or': [{'createdCoursePaths': ?0}, {'enrolledCoursePaths': ?0}]}")
    @Update("{'$pull': {'createdCoursePaths': ?0, 'enrolledCoursePaths': ?0}}")
    long removeCourseFromAllUsers(String coursePathId);
}

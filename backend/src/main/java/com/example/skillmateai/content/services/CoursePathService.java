package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import com.example.skillmateai.content.entities.ProgressEntry;
import com.example.skillmateai.content.entities.ReviewEntity;
import com.example.skillmateai.content.repositories.CoursePathRepository;
import com.example.skillmateai.content.repositories.TopicRepository;
import com.example.skillmateai.content.repositories.UserCourseProgressRepository;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.user.utilities.GetAuthenticatedUserUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CoursePathService {

    private static final int MAX_EXISTING_COURSES = 3;

    private final CoursePathRepository coursePathRepository;
    private final UserCourseProgressRepository userCourseProgressRepository;
    private final GetAuthenticatedUserUtil getAuthenticatedUserUtil;
    private final UserRepository userRepository;
    private final TopicRepository topicRepository;
    private final CourseAccess courseAccess;
    private final CourseCopies courseCopies;

    public Map<String,Object> getMyCoursePaths(){
        try {
            UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
            if(user == null){
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
            }
            
            // Get created course paths
            List<String> createdCourseIds = user.getCreatedCoursePaths() != null ? user.getCreatedCoursePaths() : new ArrayList<>();
            List<CoursePathEntity> createdCoursePaths = new ArrayList<>();
            if(!createdCourseIds.isEmpty()){
                createdCoursePaths = coursePathRepository.findAllById(createdCourseIds);
            }
            
            // Get enrolled course paths  
            List<String> enrolledCourseIds = user.getEnrolledCoursePaths() != null ? user.getEnrolledCoursePaths() : new ArrayList<>();
            List<CoursePathEntity> enrolledCoursePaths = new ArrayList<>();
            if(!enrolledCourseIds.isEmpty()){
                enrolledCoursePaths = coursePathRepository.findAllById(enrolledCourseIds);
            }
            
            Map<String,Object> response = new HashMap<>();
            response.put("createdCoursePaths", createdCoursePaths);
            response.put("enrolledCoursePaths", enrolledCoursePaths);
            return response;
        } catch (ResponseStatusException e){
            throw e;
        } catch (Exception e){
            log.error("Unexpected error fetching user course paths: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error fetching course paths");
        }
    }

    public Map<String,Object> enrollInCoursePath(String coursePathId){
        try {
            UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
            if(user == null){
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
            }
            
            CoursePathEntity coursePath = courseAccess.findVisible(coursePathId, user);
            
            // Check if user already enrolled
            if(userCourseProgressRepository.findByUserIdAndCoursePathId(user.getId(), coursePathId).isPresent()){
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Already enrolled in this course path");
            }
            
            // Create progress entries for all topics
            List<ProgressEntry> progressEntries = coursePath.getTopics().stream().map(topicId -> ProgressEntry.builder()
                    .topicId(topicId)
                    .isCovered(false)
                    .lastUpdated(System.currentTimeMillis())
                    .build()).collect(Collectors.toList());

            // Create user progress
            UserCourseProgressEntity progress = UserCourseProgressEntity.builder()
                    .userId(user.getId())
                    .coursePathId(coursePathId)
                    .startedAt(System.currentTimeMillis())
                    .readiness(0)
                    .progress(progressEntries)
                    .build();
            userCourseProgressRepository.save(progress);
            
            // Update user's enrolled course paths
            userRepository.addEnrolledCourse(user.getId(), coursePathId);
            
            Map<String,Object> response = new HashMap<>();
            response.put("progressId", progress.getId());
            response.put("coursePath", coursePath);
            return response;
        } catch (ResponseStatusException e){
            throw e;
        } catch (Exception e){
            log.error("Unexpected error enrolling in course path: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error enrolling in course path");
        }
    }



    // Search similar course paths by title using case-insensitive one-word match (OR across tokens)
    public List<CoursePathEntity> searchSimilarCoursePaths(String query){
        try {
            if(query == null || query.isBlank()){
                return new ArrayList<>();
            }

            // Clean and prepare tokens (alphanumeric words), case-insensitive
            String cleanQuery = query.toLowerCase().replaceAll("[^a-zA-Z0-9\\s]", " ");
            String[] rawTerms = cleanQuery.trim().split("\\s+");
            List<String> terms = Arrays.stream(rawTerms)
                    .filter(t -> t != null && !t.isBlank())
                    .distinct()
                    .collect(Collectors.toList());

            if(terms.isEmpty()){
                return new ArrayList<>();
            }

            // Build a single regex that matches any token: .*(term1|term2|term3).*
            // We already removed non-alphanumerics, so simple alternation is safe for Mongo regex
            String alternation = String.join("|", terms);
            String pattern = ".*(" + alternation + ").*";

            List<CoursePathEntity> results = coursePathRepository.findByTitleRegex(pattern);

            // Optional: sort by simple relevance = number of matched tokens in title
            final List<String> tokens = terms;
            results.sort((a, b) -> {
                String at = a.getTitle() != null ? a.getTitle().toLowerCase() : "";
                String bt = b.getTitle() != null ? b.getTitle().toLowerCase() : "";
                long ac = tokens.stream().filter(at::contains).count();
                long bc = tokens.stream().filter(bt::contains).count();
                return Long.compare(bc, ac);
            });

            // De-duplicate if needed and return
            return results.stream().distinct().collect(Collectors.toList());

        } catch (Exception e){
            log.error("Unexpected error searching course paths: {}", e.getMessage(), e);
            return new ArrayList<>();
        }
    }
    

    public Map<String,Object> addReviewToCoursePath(String coursePathId, Integer rating, String comment){
        try {
            UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
            if(user == null){
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
            }
            
            if(rating == null || rating < 1 || rating > 5){
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rating must be between 1 and 5");
            }
            
            CoursePathEntity coursePath = courseAccess.findVisible(coursePathId, user);
            
            // Check if user already reviewed
            if(coursePath.getReviews() != null && coursePath.getReviews().stream()
                    .anyMatch(review -> review.getReviewerId().equals(user.getId()))){
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You have already reviewed this course path");
            }
            
            // Create review
            ReviewEntity review = ReviewEntity.builder()
                    .reviewerId(user.getId())
                    .reviewerName(user.getFirstName() + " " + (user.getLastName() != null ? user.getLastName() : ""))
                    .rating(rating)
                    .comment(comment != null ? comment : "")
                    .reviewDate(System.currentTimeMillis())
                    .build();
            
            // Add review to course path
            if(coursePath.getReviews() == null){
                coursePath.setReviews(new ArrayList<>());
            }
            coursePath.getReviews().add(review);
            
            // Calculate new average rating
            double avgRating = coursePath.getReviews().stream()
                    .mapToInt(ReviewEntity::getRating)
                    .average()
                    .orElse(0.0);
            coursePath.setAverageRating(avgRating);
            
            coursePathRepository.save(coursePath);
            
            Map<String,Object> response = new HashMap<>();
            response.put("review", review);
            response.put("newAverageRating", avgRating);
            response.put("totalReviews", coursePath.getReviews().size());
            return response;
        } catch (ResponseStatusException e){
            throw e;
        } catch (Exception e){
            log.error("Unexpected error adding review: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error adding review");
        }
    }

    public CoursePathEntity getCoursePathById(String coursePathId){
        try {
            UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
            if(user == null){
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
            }
            
            return courseAccess.findVisible(coursePathId, user);
        } catch (ResponseStatusException e){
            throw e;
        } catch (Exception e){
            log.error("Unexpected error fetching course path by ID: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error fetching course path");
        }
    }

    /** What the user can do with the course. */
    public CourseAccess.Access getMyAccess(CoursePathEntity coursePath){
        return courseAccess.of(coursePath, getAuthenticatedUserUtil.getAuthenticatedUser());
    }

    /** Creates a private copy that belongs to the user, and returns its ID. */
    public String copy(String coursePathId, String requestKey){
        CoursePathEntity original = getCoursePathById(coursePathId);
        return courseCopies.copy(original, getTopics(original), getAuthenticatedUserUtil.getAuthenticatedUser(), requestKey);
    }

    public void setPublished(String coursePathId, boolean published){
        CoursePathEntity coursePath = courseAccess.findOwn(coursePathId, getAuthenticatedUserUtil.getAuthenticatedUser());
        if(!published && courseAccess.hasOtherLearners(coursePath)){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Other learners are enrolled in this course, so it has to stay public");
        }
        coursePathRepository.setPublished(coursePathId, published);
    }

    /** The best-rated courses for the same subject and level, ignoring case and spacing. */
    public List<CoursePathEntity> findExisting(String subject, String level){
        if(subject.isBlank() || level.isBlank()){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Subject and difficulty are required");
        }
        return coursePathRepository.findBySubjectAndLevel(exactly(subject), exactly(subject + CoursePathEntity.TITLE_SUFFIX), exactly(level),
                Sort.by(Sort.Order.desc("averageRating"), Sort.Order.desc("createdAt")), Limit.of(MAX_EXISTING_COURSES));
    }

    private static String exactly(String text){
        return Arrays.stream(text.trim().split("\\s+")).map(Pattern::quote).collect(Collectors.joining("\\s+", "^\\s*", "\\s*$"));
    }

    /** Topics of a course path, in course order. */
    public List<TopicEntity> getTopics(CoursePathEntity coursePath){
        if(coursePath.getTopics() == null){
            return new ArrayList<>();
        }
        Map<String, TopicEntity> topicsById = topicRepository.findAllById(coursePath.getTopics()).stream()
                .collect(Collectors.toMap(TopicEntity::getId, topic -> topic));
        return coursePath.getTopics().stream().map(topicsById::get).filter(Objects::nonNull).collect(Collectors.toList());
    }

    /** The authenticated user's readiness (0-100) keyed by course path ID. */
    public Map<String, Integer> getMyReadiness(){
        UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
        if(user == null){
            return Map.of();
        }
        return userCourseProgressRepository.findByUserId(user.getId()).stream()
                .collect(Collectors.toMap(UserCourseProgressEntity::getCoursePathId,
                        progress -> progress.getReadiness() != null ? progress.getReadiness() : 0, Math::max));
    }
}

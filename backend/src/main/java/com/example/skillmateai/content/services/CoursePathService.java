package com.example.skillmateai.content.services;

import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.GenerationJobEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import com.example.skillmateai.content.entities.ProgressEntry;
import com.example.skillmateai.content.entities.ReviewEntity;
import com.example.skillmateai.content.repositories.CoursePathRepository;
import com.example.skillmateai.content.repositories.GenerationJobRepository;
import com.example.skillmateai.content.repositories.TopicRepository;
import com.example.skillmateai.content.repositories.UserCourseProgressRepository;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.repositories.UserRepository;
import com.example.skillmateai.user.utilities.GetAuthenticatedUserUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CoursePathService {

    private static final long STALE_JOB_MILLIS = 10 * 60 * 1000;

    private final CoursePathRepository coursePathRepository;
    private final UserCourseProgressRepository userCourseProgressRepository;
    private final GetAuthenticatedUserUtil getAuthenticatedUserUtil;
    private final UserRepository userRepository;
    private final TopicRepository topicRepository;
    private final GenerationJobRepository generationJobRepository;

    @Value("${aiAnalyzer.baseUrl}")
    private String aiAnalyzerBaseUrl;

    @Value("${aiAnalyzer.apiKey:}")
    private String aiAnalyzerApiKey;

    private final RestTemplate restTemplate = createRestTemplate();

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(30_000); // long enough for a sleeping analyzer to wake up
        return new RestTemplate(factory);
    }

    private ResponseEntity<Map<String,Object>> callAnalyzer(String subject, String difficulty, String email){
        Map<String, Object> requestBody = Map.of(
                "subject", subject,
                "difficulty", difficulty.toLowerCase(),
                "email", email
        );
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if(!aiAnalyzerApiKey.isBlank()){
            headers.set("X-API-Key", aiAnalyzerApiKey);
        }
        HttpEntity<Map<String,Object>> entity = new HttpEntity<>(requestBody, headers);
        Map<String, Object> aiResponse;
        try {
            @SuppressWarnings("rawtypes")
            ResponseEntity<Map> response = restTemplate.postForEntity(aiAnalyzerBaseUrl + "/api/v1/generate-course-path", entity, Map.class);
            @SuppressWarnings("unchecked") Map<String,Object> body = response.getBody();
            aiResponse = body;
            // Propagate analyzer status (e.g., 202 ACCEPTED)
            if(aiResponse == null){
                log.error("AI analyzer returned null body with status: {}", response.getStatusCode());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI Analyzer unreachable");
            }
            if(!(Boolean.TRUE.equals(aiResponse.get("success")))){
                log.error("AI analyzer returned unsuccessful response: {}", aiResponse);
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to generate course path");
            }
            return ResponseEntity.status(response.getStatusCode()).body(aiResponse);
        } catch (RestClientException e){
            log.error("AI analyzer call failed: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI Analyzer unreachable");
        }
        
    }

    public ResponseEntity<Map<String,Object>> generateAndPersistCoursePath(String subject, String difficulty){
        try {
            UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
            if(user == null){
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
            }
            if(subject == null || subject.isBlank() || difficulty == null || difficulty.isBlank()){
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Subject and difficulty are required");
            }

            ResponseEntity<Map<String,Object>> aiResponse = callAnalyzer(subject, difficulty, user.getEmail());
            return aiResponse;
        } catch (ResponseStatusException e){
            throw e; // bubble up for controller to format
        } catch (Exception e){
            log.error("Unexpected error generating course path: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error generating course path");
        }
    }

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
            
            // Check if course path exists
            CoursePathEntity coursePath = coursePathRepository.findById(coursePathId).orElse(null);
            if(coursePath == null){
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Course path not found");
            }
            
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
            if(user.getEnrolledCoursePaths() == null){
                user.setEnrolledCoursePaths(new ArrayList<>());
            }
            user.getEnrolledCoursePaths().add(coursePathId);
            userRepository.save(user);
            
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
            
            CoursePathEntity coursePath = coursePathRepository.findById(coursePathId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Course path not found"));
            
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
            
            Optional<CoursePathEntity> coursePathOpt = coursePathRepository.findById(coursePathId);
            if(coursePathOpt.isEmpty()){
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Course path not found");
            }
            
            return coursePathOpt.get();
        } catch (ResponseStatusException e){
            throw e;
        } catch (Exception e){
            log.error("Unexpected error fetching course path by ID: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error fetching course path");
        }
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

    public GenerationJobEntity getGenerationJob(String requestId){
        UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
        // Someone else's job is reported as missing rather than forbidden
        GenerationJobEntity job = generationJobRepository.findById(requestId)
                .filter(j -> user != null && user.getEmail().equals(j.getUserEmail()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation request not found"));

        // The analyzer updates the job after every topic, so a long silence means it died
        if(!job.isFinished() && System.currentTimeMillis() - job.getUpdatedAt() > STALE_JOB_MILLIS){
            job.setStatus("FAILED");
            job.setError("Course generation was interrupted. Please try again.");
        }
        return job;
    }
}

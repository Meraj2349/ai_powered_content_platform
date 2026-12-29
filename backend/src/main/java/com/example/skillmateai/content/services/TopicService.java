package com.example.skillmateai.content.services;

import com.example.skillmateai.content.dtos.TopicView;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.ProgressEntry;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.UserCourseProgressEntity;
import com.example.skillmateai.content.repositories.TopicRepository;
import com.example.skillmateai.content.repositories.UserCourseProgressRepository;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.user.utilities.GetAuthenticatedUserUtil;
import com.example.skillmateai.video.Videos;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class TopicService {

    private final TopicRepository topicRepository;
    private final UserCourseProgressRepository userCourseProgressRepository;
    private final GetAuthenticatedUserUtil getAuthenticatedUserUtil;
    private final Videos videos;
    private final CourseAccess courseAccess;
    private final VideoRepairs repairs;
    private final CourseProgress courseProgress;

    public TopicEntity getTopicById(String topicId){
        try {
            return topicRepository.findById(topicId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Topic not found"));
        } catch (ResponseStatusException e){
            throw e;
        } catch (Exception e){
            log.error("Unexpected error fetching topic: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error fetching topic");
        }
    }

    /** The topic, if the user may see a course it is in. */
    public TopicEntity getVisibleTopic(String topicId){
        courseAccess.requireVisibleTopic(topicId, getAuthenticatedUserUtil.getAuthenticatedUser());
        return getTopicById(topicId);
    }

    /** The topics as the user sees them, with their choice of videos. */
    public List<TopicView> forLearner(CoursePathEntity course, List<TopicEntity> topics){
        UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
        Map<String, String> chosen = new HashMap<>();
        userCourseProgressRepository.findByUserIdAndCoursePathId(user.getId(), course.getId())
                .ifPresent(progress -> progress.getProgress().forEach(entry -> chosen.put(entry.getTopicId(), entry.getVideoId())));
        Set<String> gone = videos.unavailable(topics.stream().flatMap(topic -> topic.getAllVideoIds().stream()).toList());
        Set<String> searching = repairs.searching(topics.stream().map(TopicEntity::getId).toList());
        return topics.stream().map(topic -> TopicView.of(topic, working(topic, gone), chosen.get(topic.getId()),
                searching.contains(topic.getId()))).toList();
    }

    private static List<String> working(TopicEntity topic, Set<String> gone){
        return topic.getAllVideoIds().stream().filter(id -> !gone.contains(id)).toList();
    }

    /** Shows the user another one of the topic's videos from now on. */
    public void chooseVideo(String progressId, String topicId, String videoId){
        findEntry(findOwnProgress(progressId), topicId);
        TopicEntity topic = getTopicById(topicId);
        if(!working(topic, videos.unavailable(topic.getAllVideoIds())).contains(videoId)){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This video can't be chosen. Please reload the page.");
        }
        userCourseProgressRepository.chooseVideo(progressId, topicId, videoId);
    }

    public Map<String,Object> toggleTopicCoveredStatus(String progressId, String topicId){
        boolean covered = findEntry(findOwnProgress(progressId), topicId).isCovered();
        if(userCourseProgressRepository.changeCovered(progressId, topicId, covered, !covered, System.currentTimeMillis()) == 0){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This topic was changed meanwhile. Please reload the page.");
        }

        UserCourseProgressEntity progress = courseProgress.updateReadiness(progressId);
        List<ProgressEntry> entries = progress.getProgress();

        Map<String,Object> response = new HashMap<>();
        response.put("topicId", topicId);
        response.put("progressId", progressId);
        response.put("action", covered ? "unmarked" : "marked as covered");
        response.put("isCovered", !covered);
        response.put("newReadiness", progress.getReadiness());
        response.put("coveredTopics", entries.stream().filter(ProgressEntry::isCovered).count());
        response.put("totalTopics", entries.size());
        return response;
    }

    private UserCourseProgressEntity findOwnProgress(String progressId){
        UserEntity user = getAuthenticatedUserUtil.getAuthenticatedUser();
        if(user == null){
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
        }
        UserCourseProgressEntity progress = userCourseProgressRepository.findById(progressId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Progress not found"));
        if(!progress.getUserId().equals(user.getId())){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You don't have permission to modify this progress");
        }
        return progress;
    }

    private static ProgressEntry findEntry(UserCourseProgressEntity progress, String topicId){
        return progress.getProgress().stream().filter(entry -> entry.getTopicId().equals(topicId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Topic not found in this progress"));
    }
}

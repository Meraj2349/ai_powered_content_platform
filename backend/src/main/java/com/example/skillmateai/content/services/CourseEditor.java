package com.example.skillmateai.content.services;

import com.example.skillmateai.content.dtos.OutlineRequest;
import com.example.skillmateai.content.dtos.OutlineRequest.TopicLine;
import com.example.skillmateai.content.entities.CoursePathEntity;
import com.example.skillmateai.content.entities.TopicEntity;
import com.example.skillmateai.content.entities.VideoInfo;
import com.example.skillmateai.content.repositories.CoursePathRepository;
import com.example.skillmateai.content.repositories.TopicRepository;
import com.example.skillmateai.content.utilities.TopicNames;
import com.example.skillmateai.user.entities.UserEntity;
import com.example.skillmateai.video.Videos;
import com.example.skillmateai.video.domain.VideoId;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Changes a course's title and topics.
 *
 * <p>The course itself is changed in one step, which only succeeds if nobody changed it since the learner
 * loaded it. Everything that follows from it can be repeated, so sending an interrupted request again finishes it.
 */
@Service
@RequiredArgsConstructor
public class CourseEditor {

    private static final int MAX_TITLE = 250; // a generated title is a subject of up to 200 characters and a suffix

    private final CourseAccess access;
    private final CoursePathRepository courses;
    private final TopicRepository topics;
    private final CourseProgress progress;
    private final Videos videos;
    private final VideoRepairs repairs;
    private final SearchAllowance searches;

    public void edit(String courseId, UserEntity user, OutlineRequest request) {
        CoursePathEntity course = access.findOwn(courseId, user);
        String title = request.title() == null ? "" : request.title().strip();
        require(!title.isEmpty() && title.length() <= MAX_TITLE, "The title must have 1 to %d characters".formatted(MAX_TITLE));
        List<TopicEntity> outline = outline(course, request);
        List<String> ids = outline.stream().map(TopicEntity::getId).toList();

        boolean isRepeated = course.getRevision() == request.revision() + 1 && title.equals(course.getTitle()) && ids.equals(course.getTopics());
        if (!isRepeated) {
            change(course, user, request.revision(), title, outline);
        }
        finish(courses.findById(courseId).orElseThrow(CourseEditor::outdated), outline);
    }

    /** The requested topics. Those of an existing topic only have its ID and name. */
    private static List<TopicEntity> outline(CoursePathEntity course, OutlineRequest request) {
        List<TopicLine> lines = request.topics() == null ? List.of() : request.topics();
        require(lines.stream().allMatch(line -> line != null), "Every topic needs a name");
        List<String> names = TopicNames.validated(lines.stream().map(TopicLine::name).toList(), CourseAccess.maxTopics(course));
        Set<String> used = new HashSet<>();
        List<TopicEntity> outline = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            TopicLine line = lines.get(i);
            if (line.id() != null && !topicsOf(course).contains(line.id())) {
                throw course.getRevision() != request.revision() ? outdated()
                        : new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"%s\" isn't in this course".formatted(names.get(i)));
            }
            TopicEntity topic = line.id() == null
                    ? newTopic(course.getId(), request.revision(), names.get(i), line.videoUrl())
                    : TopicEntity.builder().id(line.id()).name(names.get(i)).build();
            require(used.add(topic.getId()), "A topic is in the list twice");
            outline.add(topic);
        }
        return outline;
    }

    /** Its ID follows from the request, so that repeating the request doesn't create it twice. */
    private static TopicEntity newTopic(String courseId, int revision, String name, String videoUrl) {
        String videoId = videoUrl == null || videoUrl.isBlank() ? null : VideoId.fromUrl(withScheme(videoUrl.strip()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"%s\" needs a link to a YouTube video".formatted(name)));
        String key = String.join("\n", courseId, "" + revision, name, "" + videoId);
        return TopicEntity.builder()
                .id("topic-" + UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)))
                .name(name)
                .videoInfo(videoId == null ? null : VideoInfo.of(videoId))
                .prerequisites(List.of())
                .build();
    }

    private static String withScheme(String url) {
        return url.contains("://") ? url : "https://" + url;
    }

    private void change(CoursePathEntity course, UserEntity user, int revision, String title, List<TopicEntity> outline) {
        if (course.getRevision() != revision) {
            throw outdated();
        }
        if (access.hasOtherLearners(course)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Others are learning with this course now. Please make a copy to edit.");
        }
        List<String> ids = outline.stream().map(TopicEntity::getId).toList();
        List<TopicEntity> added = outline.stream().filter(topic -> !topicsOf(course).contains(topic.getId())).toList();
        List<String> withoutVideo = added.stream().filter(topic -> topic.getVideoInfo() == null).map(TopicEntity::getId).toList();
        if (!searches.take(user.getId(), withoutVideo)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Videos can be searched for %d added topics a day. Please add a link to a YouTube video to the others.".formatted(searches.maxPerDay()));
        }
        topics.saveAll(added);
        if (courses.changeOutline(course.getId(), revision, title, ids) == 0) {
            throw outdated(); // someone was faster; unused topics do no harm
        }
        topicsOf(course).stream().filter(id -> !ids.contains(id)).forEach(this::deleteIfUnused);
    }

    private void finish(CoursePathEntity course, List<TopicEntity> outline) {
        outline.forEach(topic -> topics.rename(topic.getId(), topic.getName()));
        topics.removeOtherPrerequisites(course.getTopics());
        progress.alignAll(course);
        topics.findAllById(course.getTopics()).forEach(topic -> {
            videos.registerUnchecked(topic.getAllVideoIds());
            repairs.queueIfNeeded(topic);
        });
    }

    private static List<String> topicsOf(CoursePathEntity course) {
        return course.getTopics() == null ? List.of() : course.getTopics();
    }

    private void deleteIfUnused(String topicId) {
        if (courses.findByTopicsContaining(topicId).isEmpty()) {
            topics.deleteById(topicId);
        }
    }

    private static ResponseStatusException outdated() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "This course was changed meanwhile. Please reload the page.");
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }
}

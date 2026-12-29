package com.example.skillmateai.content.entities;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;

@Document(collection = "content_coursePath")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CoursePathEntity {

    public static final String TITLE_SUFFIX = " Learning Path";
    
    @Id
    private String id;

    private String creatorId;
    private String subject; // missing on older courses, whose title has it
    private String title;
    private String description;
    private String targetLevel;// e.g. Beginner, Intermediate, Advanced
    private long createdAt;
    private String createdBy;
    private String originalAuthor; // set if this is a copy
    private Boolean published; // false: only its creator can see it; missing on generated and older courses, which are public
    private int revision; // grows with every edit, so that an outdated page can't overwrite newer changes
    private List<String> topics; // references to topic IDs
    private List<ReviewEntity> reviews; // Course ratings and reviews
    private Double averageRating; // Calculated average rating

    public String subjectOrTitle() {
        if (subject != null) {
            return subject;
        }
        return title == null ? "" : title.replace(TITLE_SUFFIX, "");
    }
}

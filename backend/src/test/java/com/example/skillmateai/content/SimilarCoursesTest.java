package com.example.skillmateai.content;

import com.example.skillmateai.ApiTest;
import com.example.skillmateai.content.entities.CoursePathEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Finding courses that make generating another one unnecessary. */
class SimilarCoursesTest extends ApiTest {

    private void course(String id, String subject, String level, Double rating) {
        mongo.save(CoursePathEntity.builder().id(id).subject(subject).title(subject + " Learning Path")
                .targetLevel(level).averageRating(rating).topics(List.of()).build());
    }

    private List<String> similar(String subject, String level) throws Exception {
        return send(get(COURSE + "/similar").param("subject", subject).param("difficulty", level)
                .header("Authorization", "Bearer " + token), null, 200).get("coursePaths").findValuesAsText("id");
    }

    @Test
    void ignoresCaseAndSpacing() throws Exception {
        course("c1", "Data Science", "beginner", null);
        assertThat(similar("  data   SCIENCE ", "Beginner")).containsExactly("c1");
    }

    @Test
    void theWholeSubjectAndTheLevelMustMatch() throws Exception {
        course("java", "Java", "beginner", null);
        course("script", "JavaScript", "beginner", null);
        course("advanced", "Java", "advanced", null);
        assertThat(similar("Java", "beginner")).containsExactly("java");
        assertThat(similar("Rust", "beginner")).isEmpty();
    }

    @Test
    void symbolsAreTakenLiterally() throws Exception {
        course("cpp", "C++", "beginner", null);
        course("c", "Ccc", "beginner", null);
        assertThat(similar("c++", "beginner")).containsExactly("cpp");
        assertThat(similar(".*", "beginner")).isEmpty();
        assertThat(similar("\\E.*\\Q", "beginner")).isEmpty();
    }

    @Test
    void olderCoursesAreFoundByTheirTitle() throws Exception {
        mongo.save(CoursePathEntity.builder().id("old").title("Python Learning Path").targetLevel("Beginner").build());
        assertThat(similar("python", "beginner")).containsExactly("old");
    }

    @Test
    void theThreeBestRatedComeFirst() throws Exception {
        course("unrated", "Python", "beginner", null);
        course("good", "Python", "beginner", 4.0);
        course("best", "Python", "beginner", 5.0);
        course("bad", "Python", "beginner", 1.0);
        assertThat(similar("Python", "beginner")).containsExactly("best", "good", "bad");
    }

    @Test
    void aSubjectIsRequired() throws Exception {
        send(get(COURSE + "/similar").param("subject", " ").param("difficulty", "beginner")
                .header("Authorization", "Bearer " + token), null, 400);
    }
}

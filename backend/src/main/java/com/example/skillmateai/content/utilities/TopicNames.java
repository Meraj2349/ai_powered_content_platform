package com.example.skillmateai.content.utilities;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Rules for a course's list of topics as written by a learner. */
public final class TopicNames {

    public static final int MAX_LENGTH = 300;

    private TopicNames() {}

    /** The same limits as in the worker's course.py. */
    public static int maxFor(String level) {
        return switch (level == null ? "" : level.toLowerCase(Locale.ROOT)) {
            case "beginner" -> 15;
            case "intermediate" -> 25;
            default -> 50;
        };
    }

    /** The names without surrounding spaces. Throws a 400 error with an explanation if they can't be used. */
    public static List<String> validated(List<String> names, int max) {
        require(names != null && !names.isEmpty(), "A course needs at least one topic");
        require(names.size() <= max, "A course at this level can have at most %d topics".formatted(max));
        require(names.stream().allMatch(name -> name != null && !name.isBlank()), "Every topic needs a name");
        List<String> trimmed = names.stream().map(String::strip).toList();
        require(trimmed.stream().allMatch(name -> name.length() <= MAX_LENGTH), "A topic can have at most %d characters".formatted(MAX_LENGTH));
        Set<String> seen = new HashSet<>();
        for (String name : trimmed) {
            require(seen.add(normalized(name)), "\"%s\" is in the list twice".formatted(name));
        }
        return trimmed;
    }

    /** Ignores case, spacing and punctuation, except "#", which matters in names like C#. */
    private static String normalized(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{P}&&[^#]]+", " ").strip();
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }
}

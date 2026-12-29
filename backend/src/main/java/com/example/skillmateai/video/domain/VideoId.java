package com.example.skillmateai.video.domain;

import java.util.regex.Pattern;

/** YouTube's 11-character video IDs. */
public final class VideoId {

    private static final Pattern FORMAT = Pattern.compile("[\\w-]{11}");

    private VideoId() {}

    public static boolean isValid(String id) {
        return id != null && FORMAT.matcher(id).matches();
    }
}

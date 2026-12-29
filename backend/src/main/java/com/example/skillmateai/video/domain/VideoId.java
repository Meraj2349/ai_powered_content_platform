package com.example.skillmateai.video.domain;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** YouTube's 11-character video IDs. */
public final class VideoId {

    private static final Pattern FORMAT = Pattern.compile("[\\w-]{11}");

    private static final Pattern URL = Pattern.compile(
            "https://(?:(?:www\\.|m\\.)?youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/)|youtu\\.be/)([\\w-]{11}).*");

    private VideoId() {}

    public static Optional<String> fromUrl(String url) {
        Matcher matcher = URL.matcher(url == null ? "" : url);
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    public static boolean isValid(String id) {
        return id != null && FORMAT.matcher(id).matches();
    }
}

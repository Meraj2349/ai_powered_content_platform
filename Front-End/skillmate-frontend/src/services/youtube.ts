import type { Topic } from "./api";

/** Embed URL limited to the topic's segment, or null if this isn't a YouTube video. */
export const youtubeEmbedUrl = (video: Topic["videoInfo"]): string | null => {
  const id = video?.youtubeUrl?.match(
    /^https:\/\/(?:(?:www\.|m\.)?youtube\.com\/(?:watch\?(?:.*&)?v=|shorts\/)|youtu\.be\/)([\w-]{11})/
  )?.[1];
  if (!id) return null;

  const params = new URLSearchParams();
  if (video?.startTime) params.set("start", String(video.startTime));
  if (video?.endTime) params.set("end", String(video.endTime));
  return `https://www.youtube-nocookie.com/embed/${id}?${params}`;
};

import type { Topic } from "./api";

/** Embed URL of the topic's video, or null if there is none. */
export const youtubeEmbedUrl = ({ videoId, videoInfo }: Topic): string | null => {
  if (!videoId) return null;
  const params = new URLSearchParams();
  // Older courses play only a part of their original video
  if (videoInfo?.youtubeUrl?.includes(videoId)) {
    if (videoInfo.startTime) params.set("start", String(videoInfo.startTime));
    if (videoInfo.endTime) params.set("end", String(videoInfo.endTime));
  }
  return `https://www.youtube-nocookie.com/embed/${videoId}?${params}`;
};

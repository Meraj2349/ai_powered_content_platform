"""Video search through the official YouTube Data API."""
import time
from typing import Any, Callable, Dict, List, Optional, Sequence

import httpx

from src.generation.ports import ProviderError, QuotaExhausted, Video
from src.generation.retry import with_retries

BASE_URL = "https://www.googleapis.com/youtube/v3"
RESULTS_PER_SEARCH = 5


class YouTubeDataApiSearch:
    def __init__(self, api_key: str, client: Optional[httpx.Client] = None,
                 sleep: Callable[[float], None] = time.sleep):
        self._headers = {"X-Goog-Api-Key": api_key}  # not in the URL, which ends up in logs
        self._client = client or httpx.Client(timeout=20)
        self._sleep = sleep

    def find(self, query: str) -> List[str]:
        found = self._get("search", part="id", q=query, type="video", videoEmbeddable="true",
                          maxResults=RESULTS_PER_SEARCH)
        return [item["id"]["videoId"] for item in found.get("items", [])]

    def details(self, video_ids: Sequence[str]) -> List[Video]:
        if not video_ids:
            return []
        # Deleted and private videos are missing from the answer
        items = self._get("videos", part="snippet,statistics,contentDetails,status", id=",".join(video_ids)).get("items", [])
        playable = {item["id"]: _to_video(item) for item in items if _is_playable(item)}
        return [playable[video_id] for video_id in video_ids if video_id in playable]

    def _get(self, path: str, **params: Any) -> Dict[str, Any]:
        def request() -> Dict[str, Any]:
            try:
                response = self._client.get(f"{BASE_URL}/{path}", params=params, headers=self._headers)
            except httpx.TransportError as e:
                raise ProviderError(f"YouTube is unreachable: {type(e).__name__}", temporary=True) from e
            if response.is_success:
                return response.json()
            raise _to_error(response)

        return with_retries(request, self._sleep)


def _is_playable(item: Dict[str, Any]) -> bool:
    status = item.get("status", {})
    return (status.get("embeddable", True)
            and status.get("privacyStatus", "public") != "private"
            and status.get("uploadStatus", "processed") in ("processed", "uploaded"))


def _to_video(item: Dict[str, Any]) -> Video:
    snippet = item.get("snippet", {})
    return Video(
        id=item["id"],
        title=snippet.get("title", ""),
        description=snippet.get("description", ""),
        channel=snippet.get("channelTitle", ""),
        views=int(item.get("statistics", {}).get("viewCount", 0)),
        duration=item.get("contentDetails", {}).get("duration", ""),
    )


def _to_error(response: httpx.Response) -> ProviderError:
    try:
        error = response.json()["error"]
        message = error.get("message", "")
        reason = (error.get("errors") or [{}])[0].get("reason", "")
    except (ValueError, KeyError, TypeError, AttributeError):
        message, reason = "", ""
    # Per-minute and per-day limits can share a reason, so the message decides
    if reason in ("quotaExceeded", "dailyLimitExceeded") or "per day" in message:
        return QuotaExhausted()
    temporary = response.status_code == 429 or response.status_code >= 500 or reason.lower().endswith("ratelimitexceeded")
    return ProviderError(f"YouTube answered {response.status_code} {reason}: {message[:200]}", temporary)

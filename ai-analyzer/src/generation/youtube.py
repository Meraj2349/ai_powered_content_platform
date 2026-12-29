"""Video search through the official YouTube Data API."""
import time
from typing import Any, Callable, Dict, List, Optional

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

    def search(self, query: str) -> List[Video]:
        # The daily limit on searches is low, so callers should make one per topic
        found = self._get("search", part="id", q=query, type="video", videoEmbeddable="true",
                          maxResults=RESULTS_PER_SEARCH)
        ids = [item["id"]["videoId"] for item in found.get("items", [])]
        if not ids:
            return []
        items = self._get("videos", part="snippet,statistics,contentDetails", id=",".join(ids)).get("items", [])
        by_id = {item["id"]: _to_video(item) for item in items}
        return [by_id[video_id] for video_id in ids if video_id in by_id]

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

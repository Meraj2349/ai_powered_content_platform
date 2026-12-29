"""The worker's connection to the Spring Boot API, which owns all data.

The messages are described in contracts/.
"""
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any, Callable, Dict, FrozenSet, List, Optional

import httpx

from src.generation.course import VideoChoice
from src.generation.ports import ProviderError
from src.generation.retry import with_retries


class JobLost(Exception):
    """Another attempt has taken over, or the job no longer exists."""


class ApiUnavailable(Exception):
    """The API can't be reached or refuses the worker."""


@dataclass(frozen=True)
class Job:
    id: str
    attempt: int
    subject: str
    level: str
    topics: Optional[List[str]]
    finished: FrozenSet[int]


@dataclass(frozen=True)
class Repair:
    """A topic that needs a new video."""
    topic_id: str
    subject: str
    level: str
    topic: str
    excluded: FrozenSet[str]


class GenerationApi:
    def __init__(self, base_url: str, key: str, client: Optional[httpx.Client] = None,
                 sleep: Callable[[float], None] = time.sleep):
        self._base_url = f"{base_url.rstrip('/')}/internal"
        self._headers = {"X-API-Key": key}
        self._client = client or httpx.Client(timeout=60)  # a sleeping API needs time to wake up
        self._sleep = sleep

    def claim(self) -> Optional[Job]:
        response = self._request("POST", "generation/claim")
        if response.status_code == 204:
            return None
        body = response.json()
        return Job(body["jobId"], body["attempt"], body["subject"], body["difficulty"], body["topics"],
                   frozenset(body["finishedTopics"]))

    def plan(self, job: Job, topics: List[str]) -> None:
        self._send(job, "plan", topics=topics)

    def save_topic(self, job: Job, position: int, choice: Optional[VideoChoice]) -> None:
        self._send(job, f"topics/{position}", **_to_message(choice))

    def renew(self, job: Job) -> None:
        self._send(job, "renew")

    def postpone(self, job: Job, until: datetime) -> None:
        self._send(job, "postpone", until=until.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"))

    def fail(self, job: Job, temporary: bool) -> None:
        self._send(job, "fail", temporary=temporary)

    def complete(self, job: Job) -> None:
        self._send(job, "complete")

    def saved_search(self, query: str) -> List[str]:
        return self._request("GET", "videos/searches", params={"query": query}).json()["videoIds"]

    def save_search(self, query: str, video_ids: List[str]) -> None:
        self._request("POST", "videos/searches", json={"query": query, "videoIds": video_ids})

    def claim_checks(self) -> List[str]:
        """Videos to check, 50 at most."""
        response = self._request("POST", "videos/checks/claim")
        return [] if response.status_code == 204 else response.json()["videoIds"]

    def save_checks(self, checked: List[str], playable: List[str]) -> None:
        self._request("POST", "videos/checks", json={"checked": checked, "playable": playable})

    def claim_repair(self) -> Optional[Repair]:
        response = self._request("POST", "videos/repairs/claim")
        if response.status_code == 204:
            return None
        body = response.json()
        return Repair(body["topicId"], body["subject"], body["difficulty"], body["topic"], frozenset(body["excludedVideoIds"]))

    def save_repair(self, repair: Repair, choice: Optional[VideoChoice]) -> None:
        self._request("POST", f"videos/repairs/{repair.topic_id}", json=_to_message(choice))

    def _send(self, job: Job, path: str, **fields: Any) -> None:
        self._request("POST", f"generation/{job.id}/{path}", json={"attempt": job.attempt, **fields})

    def _request(self, method: str, path: str, **options: Any) -> httpx.Response:
        def request() -> httpx.Response:
            try:
                response = self._client.request(method, f"{self._base_url}/{path}", headers=self._headers, **options)
            except httpx.TransportError as e:
                raise ProviderError(type(e).__name__, temporary=True) from e
            if response.status_code == 409:
                raise JobLost()
            if not response.is_success:
                raise ProviderError(f"status {response.status_code}", temporary=response.status_code >= 500)
            return response

        try:
            return with_retries(request, self._sleep)
        except ProviderError as e:
            raise ApiUnavailable(f"The API did not accept '{path}': {e}") from e


def _to_message(choice: Optional[VideoChoice]) -> Dict[str, Any]:
    if choice is None:
        return {"videoId": None, "reason": None, "alternativeVideoIds": []}
    return {"videoId": choice.video_id, "reason": choice.reason, "alternativeVideoIds": list(choice.alternatives)}

"""The worker's connection to the Spring Boot API, which owns all data.

The messages are described in contracts/generation.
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


class GenerationApi:
    def __init__(self, base_url: str, key: str, client: Optional[httpx.Client] = None,
                 sleep: Callable[[float], None] = time.sleep):
        self._base_url = f"{base_url.rstrip('/')}/internal/generation"
        self._headers = {"X-API-Key": key}
        self._client = client or httpx.Client(timeout=60)  # a sleeping API needs time to wake up
        self._sleep = sleep

    def claim(self) -> Optional[Job]:
        response = self._post("claim")
        if response.status_code == 204:
            return None
        body = response.json()
        return Job(body["jobId"], body["attempt"], body["subject"], body["difficulty"], body["topics"],
                   frozenset(body["finishedTopics"]))

    def plan(self, job: Job, topics: List[str]) -> None:
        self._send(job, "plan", topics=topics)

    def save_topic(self, job: Job, position: int, choice: Optional[VideoChoice]) -> None:
        self._send(job, f"topics/{position}", videoId=choice.video_id if choice else None,
                   reason=choice.reason if choice else None)

    def renew(self, job: Job) -> None:
        self._send(job, "renew")

    def postpone(self, job: Job, until: datetime) -> None:
        self._send(job, "postpone", until=until.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"))

    def fail(self, job: Job, temporary: bool) -> None:
        self._send(job, "fail", temporary=temporary)

    def complete(self, job: Job) -> None:
        self._send(job, "complete")

    def _send(self, job: Job, path: str, **fields: Any) -> None:
        self._post(f"{job.id}/{path}", {"attempt": job.attempt, **fields})

    def _post(self, path: str, body: Optional[Dict[str, Any]] = None) -> httpx.Response:
        def request() -> httpx.Response:
            try:
                response = self._client.post(f"{self._base_url}/{path}", json=body, headers=self._headers)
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

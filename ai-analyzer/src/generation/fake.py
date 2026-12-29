"""Stand-ins for Gemini and YouTube, for tests and for running the app without keys."""
import hashlib
import re
import time
from typing import List, Sequence, Set

from src.generation.ports import ProviderError, Video


class FakeTextModel:
    def generate(self, prompt: str) -> str:
        if "curriculum designer" not in prompt:
            return '{"videoNumber": 1, "reason": "Chosen by the fake provider"}'
        subject = re.search(r"^Subject: (.*)$", prompt, re.MULTILINE).group(1)
        if subject.lower().startswith("fail"):
            raise ProviderError("This subject always fails", temporary=False)
        return "\n".join(f"{n}. {subject} part {n}" for n in range(1, 6))


class FakeVideoSearch:
    """Finds three videos for anything. Those for subjects starting with "vanish" soon stop working."""

    def __init__(self, delay_seconds: float = 0):
        self._delay_seconds = delay_seconds
        self._vanishing: Set[str] = set()  # videos that work once
        self._vanished: Set[str] = set()

    def find(self, query: str) -> List[str]:
        time.sleep(self._delay_seconds)
        ids = _ids(query)
        if query.lower().startswith("vanish") and not self._vanished.issuperset(ids):
            self._vanishing.update(ids)
            return ids
        return _ids(f"{query} again") if self._vanished.issuperset(ids) else ids

    def details(self, video_ids: Sequence[str]) -> List[Video]:
        playable = [video_id for video_id in video_ids if video_id not in self._vanished]
        self._vanished.update(self._vanishing.intersection(playable))
        return [Video(id=video_id, title=f"Fake video {video_id}") for video_id in playable]


def _ids(text: str) -> List[str]:
    return [hashlib.sha256(f"{text}{n}".encode()).hexdigest()[:11] for n in range(3)]

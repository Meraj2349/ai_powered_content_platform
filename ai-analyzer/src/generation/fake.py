"""Stand-ins for Gemini and YouTube, for tests and for running the app without keys."""
import hashlib
import re
import time
from typing import List, Sequence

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
    def __init__(self, delay_seconds: float = 0):
        self._delay_seconds = delay_seconds

    def find(self, query: str) -> List[str]:
        time.sleep(self._delay_seconds)
        return [hashlib.sha256(f"{query}{n}".encode()).hexdigest()[:11] for n in range(3)]

    def details(self, video_ids: Sequence[str]) -> List[Video]:
        return [Video(id=video_id, title=f"Fake video {video_id}") for video_id in video_ids]

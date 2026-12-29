"""Stand-ins for Gemini and YouTube, for tests and for running the app without keys."""
import hashlib
import re
import time
from typing import List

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

    def search(self, query: str) -> List[Video]:
        time.sleep(self._delay_seconds)
        return [Video(id=hashlib.sha256(query.encode()).hexdigest()[:11], title=query)]

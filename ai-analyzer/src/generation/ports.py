"""What course generation needs from the outside world.

Real implementations are in gemini.py and youtube.py. Generation itself only
depends on this file, so a provider can be replaced without touching it.
"""
from dataclasses import dataclass
from typing import List, Protocol, Sequence


class ProviderError(RuntimeError):
    """An outside service failed. If temporary, the same request may work later."""

    def __init__(self, message: str, temporary: bool):
        super().__init__(message)
        self.temporary = temporary


class QuotaExhausted(ProviderError):
    """No more video searches today."""

    def __init__(self, message: str = "The daily video search quota is used up"):
        super().__init__(message, temporary=True)


@dataclass(frozen=True)
class Video:
    id: str
    title: str
    description: str = ""
    channel: str = ""
    views: int = 0
    duration: str = ""  # ISO 8601, e.g. PT4M13S


class TextModel(Protocol):
    def generate(self, prompt: str) -> str:
        """Answer the prompt. Raises ProviderError."""


class VideoSearch(Protocol):
    def find(self, query: str) -> List[str]:
        """IDs of embeddable videos, best match first. Only about 100 calls a day are allowed.

        Raises ProviderError or QuotaExhausted.
        """

    def details(self, video_ids: Sequence[str]) -> List[Video]:
        """Those of the videos (50 at most) that can be played in the app, in the same order. Cheap.

        Raises ProviderError or QuotaExhausted.
        """

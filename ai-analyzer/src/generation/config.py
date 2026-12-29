from typing import Mapping

from src.generation.api_client import GenerationApi
from src.generation.fake import FakeTextModel, FakeVideoSearch
from src.generation.gemini import DEFAULT_MODEL, GeminiTextModel
from src.generation.worker import Worker
from src.generation.youtube import YouTubeDataApiSearch


def build_worker(environment: Mapping[str, str]) -> Worker:
    """Create the worker from environment variables. Raises ValueError if one is missing."""

    def required(name: str) -> str:
        value = environment.get(name)
        if not value:
            raise ValueError(f"{name} must be set")
        return value

    api = GenerationApi(required("API_BASE_URL"), required("ANALYZER_API_KEY"))
    provider = environment.get("GENERATION_PROVIDER") or "real"
    if provider == "fake":
        print("⚠️ Using fake providers: courses are made up")
        return Worker(api, FakeTextModel(), FakeVideoSearch(float(environment.get("FAKE_DELAY_SECONDS") or 0)))
    if provider != "real":
        raise ValueError("GENERATION_PROVIDER must be 'real' or 'fake'")
    return Worker(
        api,
        GeminiTextModel(required("GEMINI_API_KEY"), environment.get("GEMINI_MODEL") or DEFAULT_MODEL),
        YouTubeDataApiSearch(required("YOUTUBE_API_KEY")),
    )

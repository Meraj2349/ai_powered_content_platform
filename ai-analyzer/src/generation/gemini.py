"""Text model backed by Google Gemini."""
import time
from typing import Any, Callable, Optional

import httpx
from google import genai
from google.genai import errors, types

from src.generation.ports import ProviderError
from src.generation.retry import with_retries

# Pinned: Google moves the "-latest" names between models, and the price moves with them.
DEFAULT_MODEL = "gemini-3.5-flash-lite"
TIMEOUT_MS = 60_000


class GeminiTextModel:
    def __init__(self, api_key: str, model: str = DEFAULT_MODEL, client: Optional[Any] = None,
                 sleep: Callable[[float], None] = time.sleep):
        self._client = client or genai.Client(api_key=api_key, http_options=types.HttpOptions(timeout=TIMEOUT_MS))
        self._model = model
        self._sleep = sleep

    def generate(self, prompt: str) -> str:
        return with_retries(lambda: self._request(prompt), self._sleep)

    def _request(self, prompt: str) -> str:
        try:
            text = self._client.models.generate_content(model=self._model, contents=prompt).text
        except errors.APIError as e:
            raise ProviderError(f"Gemini request failed: {str(e)[:200]}", e.code == 429 or e.code >= 500) from e
        except httpx.TransportError as e:
            raise ProviderError(f"Gemini is unreachable: {type(e).__name__}", temporary=True) from e
        if not text or not text.strip():
            raise ProviderError("Gemini returned an empty answer", temporary=True)
        return text.strip()

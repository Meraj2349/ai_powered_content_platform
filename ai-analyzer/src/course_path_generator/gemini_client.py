"""Single entry point for Gemini calls."""
import os
import time

import httpx
from dotenv import load_dotenv
from google import genai
from google.genai import errors

load_dotenv()

# Pinned: Google moves the "-latest" names between models, and the price moves with them.
DEFAULT_MODEL = "gemini-3.5-flash-lite"
MAX_ATTEMPTS = 4
FIRST_WAIT_SECONDS = 2


class GeminiError(RuntimeError):
    """Gemini did not produce a usable response."""


def _is_temporary(error: Exception) -> bool:
    if isinstance(error, errors.APIError):
        return error.code == 429 or error.code >= 500
    return isinstance(error, httpx.TransportError)


def generate_text(prompt: str) -> str:
    # One key on purpose: limits apply per project, so more keys don't add capacity
    api_key = os.getenv("GEMINI_API_KEY")
    if not api_key:
        raise GeminiError("No Gemini API key is configured (set GEMINI_API_KEY)")

    client = genai.Client(api_key=api_key)
    model = os.getenv("GEMINI_MODEL") or DEFAULT_MODEL
    for attempt in range(1, MAX_ATTEMPTS + 1):
        try:
            text = (client.models.generate_content(model=model, contents=prompt).text or "").strip()
        except (errors.APIError, httpx.HTTPError) as e:
            if attempt == MAX_ATTEMPTS or not _is_temporary(e):
                raise GeminiError(f"Gemini request failed: {str(e)[:200]}") from e
            time.sleep(FIRST_WAIT_SECONDS * 2 ** (attempt - 1))
            continue
        if not text:
            raise GeminiError("Gemini returned an empty response")
        return text

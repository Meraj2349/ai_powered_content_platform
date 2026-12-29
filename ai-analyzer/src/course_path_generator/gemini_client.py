"""Single entry point for Gemini calls, with fallback across API keys."""
import os
from typing import List

from dotenv import load_dotenv
from google import genai

load_dotenv()

# An alias rather than a pinned version, so model retirements don't break generation.
DEFAULT_MODEL = "gemini-flash-latest"
KEY_VARIABLES = ["GEMINI_API_KEY"] + [f"GEMINI_API_KEY{n}" for n in range(2, 6)]


class GeminiError(RuntimeError):
    """No configured API key produced a response."""


def get_api_keys() -> List[str]:
    return [key for key in (os.getenv(name) for name in KEY_VARIABLES) if key]


def generate_text(prompt: str) -> str:
    api_keys = get_api_keys()
    if not api_keys:
        raise GeminiError("No Gemini API key is configured (set GEMINI_API_KEY)")

    model = os.getenv("GEMINI_MODEL") or DEFAULT_MODEL
    last_error = "empty response"
    for index, api_key in enumerate(api_keys, 1):
        try:
            client = genai.Client(api_key=api_key)
            response = client.models.generate_content(model=model, contents=prompt)
            if response.text and response.text.strip():
                return response.text.strip()
            last_error = "empty response"
        except Exception as e:  # any failure: try the next key
            last_error = str(e)
        print(f"    ⚠️ Gemini key {index}/{len(api_keys)} failed: {last_error[:200]}")

    raise GeminiError(f"All {len(api_keys)} Gemini API key(s) failed: {last_error[:200]}")

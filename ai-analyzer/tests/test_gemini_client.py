import pytest
from google.genai import errors

from src.course_path_generator import gemini_client


class FakeModels:
    def __init__(self, *outcomes):
        self.outcomes, self.calls = list(outcomes), []

    def generate_content(self, model, contents):
        self.calls.append(model)
        outcome = self.outcomes.pop(0)
        if isinstance(outcome, Exception):
            raise outcome
        return type("Response", (), {"text": outcome})


def api_error(code):
    kind = errors.ServerError if code >= 500 else errors.ClientError
    return kind(code, {"error": {"message": "boom", "status": "X"}})


@pytest.fixture
def gemini(monkeypatch):
    """Install a fake SDK client; returns a function that scripts its replies."""
    monkeypatch.setenv("GEMINI_API_KEY", "key")
    monkeypatch.delenv("GEMINI_MODEL", raising=False)
    waits = []
    monkeypatch.setattr(gemini_client.time, "sleep", waits.append)

    def script(*outcomes):
        models = FakeModels(*outcomes)
        monkeypatch.setattr(gemini_client.genai, "Client", lambda api_key: type("C", (), {"models": models}))
        models.waits = waits
        return models

    return script


def test_uses_a_fixed_model_unless_overridden(gemini, monkeypatch):
    models = gemini(" ok ", "ok")
    assert gemini_client.generate_text("hi") == "ok"
    monkeypatch.setenv("GEMINI_MODEL", "other")
    gemini_client.generate_text("hi")
    assert models.calls == ["gemini-3.5-flash-lite", "other"]


@pytest.mark.parametrize("code", [429, 500, 503])
def test_waits_longer_each_time_when_overloaded(gemini, code):
    models = gemini(api_error(code), api_error(code), "ok")
    assert gemini_client.generate_text("hi") == "ok"
    assert len(models.waits) == 2
    assert models.waits[1] > models.waits[0] > 0


def test_gives_up_after_repeated_overload(gemini):
    models = gemini(*[api_error(503)] * 10)
    with pytest.raises(gemini_client.GeminiError):
        gemini_client.generate_text("hi")
    assert len(models.calls) == gemini_client.MAX_ATTEMPTS


@pytest.mark.parametrize("code", [400, 403, 404])
def test_bad_requests_are_not_retried(gemini, code):
    models = gemini(api_error(code), "ok")
    with pytest.raises(gemini_client.GeminiError):
        gemini_client.generate_text("hi")
    assert len(models.calls) == 1


def test_missing_key_is_reported(gemini, monkeypatch):
    models = gemini("ok")
    monkeypatch.delenv("GEMINI_API_KEY")
    monkeypatch.setenv("GEMINI_API_KEY2", "ignored")
    with pytest.raises(gemini_client.GeminiError):
        gemini_client.generate_text("hi")
    assert models.calls == []

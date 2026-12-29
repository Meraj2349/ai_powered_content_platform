import httpx
import pytest
from google.genai import errors

from src.generation import gemini
from src.generation.ports import ProviderError
from src.generation.retry import MAX_ATTEMPTS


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


def model(*outcomes):
    models, waits = FakeModels(*outcomes), []
    client = type("Client", (), {"models": models})
    return gemini.GeminiTextModel("key", "a-model", client=client, sleep=waits.append), models, waits


def test_returns_the_text_of_the_named_model():
    gemini_model, models, _ = model(" ok ")
    assert gemini_model.generate("hi") == "ok"
    assert models.calls == ["a-model"]


def test_the_default_model_is_a_fixed_version():
    assert "latest" not in gemini.DEFAULT_MODEL


@pytest.mark.parametrize("error", [api_error(429), api_error(500), api_error(503), httpx.ConnectError("down")])
def test_waits_longer_each_time_when_overloaded(error):
    gemini_model, _, waits = model(error, error, "ok")
    assert gemini_model.generate("hi") == "ok"
    assert waits[1] > waits[0] > 0


def test_gives_up_after_repeated_overload():
    gemini_model, models, _ = model(*[api_error(503)] * 10)
    with pytest.raises(ProviderError) as error:
        gemini_model.generate("hi")
    assert error.value.temporary
    assert len(models.calls) == MAX_ATTEMPTS


@pytest.mark.parametrize("code", [400, 403, 404])
def test_bad_requests_are_not_retried(code):
    gemini_model, models, _ = model(api_error(code), "ok")
    with pytest.raises(ProviderError) as error:
        gemini_model.generate("hi")
    assert not error.value.temporary
    assert len(models.calls) == 1


def test_an_empty_answer_is_retried():
    gemini_model, _, _ = model(None, "ok")
    assert gemini_model.generate("hi") == "ok"

import pytest
from fastapi.testclient import TestClient

from src.api_config import main
from src.generation.config import build_worker

REAL = {"API_BASE_URL": "http://api", "ANALYZER_API_KEY": "k", "GEMINI_API_KEY": "g", "YOUTUBE_API_KEY": "y"}


def test_health_answers_while_the_worker_runs(monkeypatch):
    class IdleWorker:
        ran = False

        def run(self, stop):
            IdleWorker.ran = True
            stop.wait()

    monkeypatch.setattr(main, "build_worker", lambda environment: IdleWorker())
    with TestClient(main.app) as client:
        assert client.get("/api/v1/health").json()["status"] == "healthy"
        assert client.get("/").status_code == 200
    assert IdleWorker.ran


@pytest.mark.parametrize("missing", REAL)
def test_refuses_to_start_without_its_settings(missing):
    with pytest.raises(ValueError, match=missing):
        build_worker({name: value for name, value in REAL.items() if name != missing})


def test_starts_with_real_or_fake_providers():
    build_worker(REAL)
    build_worker({"API_BASE_URL": "http://api", "ANALYZER_API_KEY": "k", "GENERATION_PROVIDER": "fake"})
    with pytest.raises(ValueError, match="GENERATION_PROVIDER"):
        build_worker({**REAL, "GENERATION_PROVIDER": "fkae"})

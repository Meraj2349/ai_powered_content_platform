import json

import mongomock
import pytest
from fastapi.testclient import TestClient

from src.api_config import main
from src.course_path_generator import create_course_path as ccp
from src.course_path_generator import gemini_client, get_topics
from src.course_path_generator import get_youtube_videos

VIDEOS = [
    {"title": "First", "url": "https://www.youtube.com/watch?v=aaa", "duration": 600, "view_count": None, "like_count": None},
    {"title": "Second", "url": "https://www.youtube.com/watch?v=bbb", "duration": 300.0, "view_count": 10},
]
EMAIL = "ada@example.com"


@pytest.fixture
def db(monkeypatch):
    database = mongomock.MongoClient()["test"]
    database["user"].insert_one({"_id": "u1", "email": EMAIL, "firstName": "Ada"})
    monkeypatch.setattr(main, "get_database", lambda: database)
    monkeypatch.delenv("ANALYZER_API_KEY", raising=False)
    return database


def fake_gemini(prompt):
    if "curriculum designer" in prompt:
        return "1. **Variables**\n2) Loops\nnot a topic"
    return "```json\n" + json.dumps({"selectedVideo": {
        "videoNumber": 2, "youtubeUrl": "https://invented.example", "title": "Invented",
        "startTimeMs": 60000, "endTimeMs": 9999999, "reason": "Clear"}}) + "\n```"


def patch_generation(monkeypatch, gemini, videos):
    monkeypatch.setattr(get_topics, "generate_text", gemini)
    monkeypatch.setattr(ccp, "generate_text", gemini)
    monkeypatch.setattr(get_youtube_videos, "search_youtube_videos", lambda *a, **k: videos)


def post(**overrides):
    body = {"subject": "Python", "difficulty": "beginner", "email": EMAIL, **overrides}
    return TestClient(main.app).post("/api/v1/generate-course-path", json=body)


def test_course_is_stored_and_job_completed(db, monkeypatch):
    patch_generation(monkeypatch, fake_gemini, VIDEOS)
    response = post()
    assert response.status_code == 202

    job = db["content_generationJob"].find_one({"_id": response.json()["requestId"]})
    assert job["status"] == "COMPLETED" and job["userEmail"] == EMAIL

    course = db["content_coursePath"].find_one({"_id": job["coursePathId"]})
    assert course["createdBy"] == "Ada" and course["creatorId"] == "u1"
    topics = [db["content_topic"].find_one({"_id": t}) for t in course["topics"]]
    assert [t["name"] for t in topics] == ["Variables", "Loops"]
    assert topics[1]["prerequisites"] == [topics[0]["_id"]]
    # The model's invented URL is ignored and its end time is clamped to the video
    assert topics[0]["videoInfo"] == {"youtubeUrl": VIDEOS[1]["url"], "title": "Second", "startTime": 60, "endTime": 300}

    user = db["user"].find_one({"_id": "u1"})
    assert user["createdCoursePaths"] == user["enrolledCoursePaths"] == [course["_id"]]
    assert len(db["content_userCourseProgress"].find_one({"userId": "u1"})["progress"]) == 2


@pytest.mark.parametrize("videos,gemini_fails", [([], False), (VIDEOS, True)])
def test_failure_is_recorded_and_nothing_is_stored(db, monkeypatch, videos, gemini_fails):
    def gemini(prompt):
        if gemini_fails:
            raise gemini_client.GeminiError("secret provider detail")
        return fake_gemini(prompt)

    patch_generation(monkeypatch, gemini, videos)
    job = db["content_generationJob"].find_one({"_id": post().json()["requestId"]})
    assert job["status"] == "FAILED"
    assert "secret" not in job["error"]
    assert db["content_coursePath"].count_documents({}) == 0


@pytest.mark.parametrize("answer", ["not json", '{"selectedVideo": null}', '{"selectedVideo": {"videoNumber": 9}}'])
def test_unusable_analysis_falls_back_to_top_result(monkeypatch, answer):
    monkeypatch.setattr(ccp, "generate_text", lambda prompt: answer)
    selected = ccp.analyze_topic_videos_with_gemini_fallback("Loops", VIDEOS, "Python", "beginner")["selectedVideo"]
    assert selected["youtubeUrl"] == VIDEOS[0]["url"]
    assert (selected["startTimeMs"], selected["endTimeMs"]) == (0, 600000)


def test_request_validation(db):
    assert post(difficulty="expert").status_code == 400
    assert post(subject="  ").status_code == 400


def test_api_key_enforced_when_configured(db, monkeypatch):
    monkeypatch.setenv("ANALYZER_API_KEY", "k")
    assert post().status_code == 401


def test_gemini_tries_next_key(monkeypatch):
    for name in gemini_client.KEY_VARIABLES:
        monkeypatch.delenv(name, raising=False)
    with pytest.raises(gemini_client.GeminiError):
        gemini_client.generate_text("hi")

    monkeypatch.setenv("GEMINI_API_KEY", "bad")
    monkeypatch.setenv("GEMINI_API_KEY2", "good")

    class Client:
        def __init__(self, api_key):
            self.key, self.models = api_key, self

        def generate_content(self, model, contents):
            if self.key == "bad":
                raise RuntimeError("quota")
            return type("Response", (), {"text": " ok "})

    monkeypatch.setattr(gemini_client.genai, "Client", Client)
    assert gemini_client.generate_text("hi") == "ok"

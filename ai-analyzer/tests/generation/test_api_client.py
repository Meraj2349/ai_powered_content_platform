"""Checks the worker against the message examples shared with the Java API."""
import json
from datetime import datetime, timezone
from pathlib import Path

import httpx
import pytest

from src.generation.api_client import ApiUnavailable, GenerationApi, JobLost
from src.generation.course import VideoChoice

CONTRACTS = Path(__file__).parents[3] / "contracts"


def example(name, folder="generation"):
    return json.loads((CONTRACTS / folder / f"{name}.json").read_text())


class Server:
    def __init__(self, *replies):
        self.replies, self.requests, self.waits = list(replies), [], []
        self.api = GenerationApi("http://api", "key", client=httpx.Client(transport=httpx.MockTransport(self)),
                                 sleep=self.waits.append)

    def __call__(self, request):
        self.requests.append(request)
        reply = self.replies.pop(0) if self.replies else 204
        if isinstance(reply, Exception):
            raise reply
        return reply if isinstance(reply, httpx.Response) else httpx.Response(reply)


def test_claims_new_and_resumed_jobs():
    server = Server(httpx.Response(200, json=example("claimed-new")), httpx.Response(200, json=example("claimed-resumed")), 204)
    new, resumed = server.api.claim(), server.api.claim()
    assert (new.id, new.attempt, new.subject, new.level) == ("job-1", 1, "Python", "beginner")
    assert (new.topics, new.finished) == (None, frozenset())
    assert (resumed.topics, resumed.finished) == (["Variables", "Loops"], frozenset({0}))
    assert server.api.claim() is None
    assert server.requests[0].url == "http://api/internal/generation/claim"
    assert server.requests[0].headers["X-API-Key"] == "key"


@pytest.mark.parametrize("send,path,message", [
    (lambda api, job: api.plan(job, ["Variables", "Loops"]), "plan", "plan"),
    (lambda api, job: api.save_topic(job, 1, VideoChoice("aaaaaaaaaaa", "Clear explanation", ("bbbbbbbbbbb", "ccccccccccc"))), "topics/1", "topic-with-video"),
    (lambda api, job: api.save_topic(job, 0, None), "topics/0", "topic-without-video"),
    (lambda api, job: api.renew(job), "renew", "renew"),
    (lambda api, job: api.postpone(job, datetime(2026, 1, 1, 8, tzinfo=timezone.utc)), "postpone", "postpone"),
    (lambda api, job: api.fail(job, temporary=True), "fail", "fail"),
    (lambda api, job: api.complete(job), "complete", "complete"),
])
def test_sends_the_agreed_messages(send, path, message):
    claimed = "claimed-new" if example(message)["attempt"] == 1 else "claimed-approved"
    server = Server(httpx.Response(200, json=example(claimed)))
    send(server.api, server.api.claim())
    assert server.requests[1].url.path == f"/internal/generation/job-1/{path}"
    assert json.loads(server.requests[1].content) == example(message)


def test_saves_and_reuses_searches():
    server = Server(204, httpx.Response(200, json=example("saved-search", "videos")))
    server.api.save_search("Python Loops", ["aaaaaaaaaaa", "bbbbbbbbbbb"])
    assert server.api.saved_search("Python Loops") == ["aaaaaaaaaaa", "bbbbbbbbbbb"]
    save, read = server.requests
    assert (save.method, save.url.path) == ("POST", "/internal/videos/searches")
    assert json.loads(save.content) == example("save-search", "videos")
    assert (read.method, read.url.path, read.url.params["query"]) == ("GET", "/internal/videos/searches", "Python Loops")
    assert read.headers["X-API-Key"] == "key"


def test_claims_and_reports_video_checks():
    server = Server(httpx.Response(200, json=example("claimed-checks", "videos")), 204, 204)
    assert server.api.claim_checks() == ["aaaaaaaaaaa", "bbbbbbbbbbb"]
    server.api.save_checks(["aaaaaaaaaaa", "bbbbbbbbbbb"], playable=["aaaaaaaaaaa"])
    assert server.api.claim_checks() == []
    assert [r.url.path for r in server.requests[:2]] == ["/internal/videos/checks/claim", "/internal/videos/checks"]
    assert json.loads(server.requests[1].content) == example("checked", "videos")


def test_claims_and_finishes_repairs():
    server = Server(httpx.Response(200, json=example("claimed-repair", "videos")), 204, 204, 204)
    repair = server.api.claim_repair()
    assert (repair.topic_id, repair.subject, repair.level, repair.topic, repair.excluded) == (
        "t1", "Python", "beginner", "Loops", frozenset({"aaaaaaaaaaa"}))
    server.api.save_repair(repair, VideoChoice("bbbbbbbbbbb", "Clear explanation", ("ccccccccccc",)))
    server.api.save_repair(repair, None)
    assert server.api.claim_repair() is None
    assert server.requests[1].url.path == "/internal/videos/repairs/t1"
    assert json.loads(server.requests[1].content) == example("repair", "videos")
    assert json.loads(server.requests[2].content) == example("repair-nothing-found", "videos")


def test_conflict_means_the_job_is_lost():
    server = Server(httpx.Response(200, json=example("claimed-new")), 409)
    job = server.api.claim()
    with pytest.raises(JobLost):
        server.api.renew(job)
    assert len(server.requests) == 2


def test_short_outages_are_bridged_and_long_ones_reported():
    server = Server(503, httpx.ConnectError("down"), 204)
    assert server.api.claim() is None
    assert len(server.waits) == 2
    with pytest.raises(ApiUnavailable):
        Server(*[503] * 20).api.claim()

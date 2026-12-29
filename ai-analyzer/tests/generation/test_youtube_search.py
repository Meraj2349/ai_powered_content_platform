import httpx
import pytest

from src.generation.ports import ProviderError, QuotaExhausted
from src.generation.youtube import YouTubeDataApiSearch

FIRST, SECOND, GONE = "aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc"


def found(*ids):
    return httpx.Response(200, json={"items": [{"id": {"videoId": i}} for i in ids]})


def details(*ids):
    return httpx.Response(200, json={"items": [{
        "id": i,
        "snippet": {"title": f"Title {i[0]}", "description": "About loops", "channelTitle": "Channel"},
        "statistics": {"viewCount": "1200"},
        "contentDetails": {"duration": "PT4M13S"},
        "status": {"uploadStatus": "processed", "privacyStatus": "public", "embeddable": True},
    } for i in ids]})


def with_status(**status):
    item = details(FIRST).json()["items"][0]
    item["status"].update(status)
    return httpx.Response(200, json={"items": [item]})


def failure(code, reason, message="boom"):
    return httpx.Response(code, json={"error": {"code": code, "message": message, "errors": [{"reason": reason}]}})


class Api:
    """Stands in for the YouTube Data API."""

    def __init__(self, *replies):
        self.replies, self.requests, self.waits = list(replies), [], []
        client = httpx.Client(transport=httpx.MockTransport(self))
        self.youtube = YouTubeDataApiSearch("secret-key", client=client, sleep=self.waits.append)

    def __call__(self, request):
        self.requests.append(request)
        reply = self.replies.pop(0)
        if isinstance(reply, Exception):
            raise reply
        return reply

    def find(self):
        return self.youtube.find("Python loops")

    def details(self, *ids):
        return self.youtube.details(ids)


def test_finds_embeddable_videos_with_a_single_request():
    api = Api(found(FIRST, SECOND))
    assert api.find() == [FIRST, SECOND]
    params = api.requests[0].url.params
    assert (params["q"], params["type"], params["videoEmbeddable"]) == ("Python loops", "video", "true")
    assert [r.url.path for r in api.requests] == ["/youtube/v3/search"]
    assert Api(found()).find() == []


def test_details_keep_the_given_order_and_leave_out_missing_videos():
    api = Api(details(SECOND, FIRST))
    videos = api.details(FIRST, SECOND, GONE)
    assert [v.id for v in videos] == [FIRST, SECOND]
    assert (videos[0].title, videos[0].channel, videos[0].views, videos[0].duration) == ("Title a", "Channel", 1200, "PT4M13S")
    assert api.requests[0].url.path == "/youtube/v3/videos"
    assert api.requests[0].url.params["id"] == f"{FIRST},{SECOND},{GONE}"


@pytest.mark.parametrize("status,playable", [
    ({}, True),
    ({"privacyStatus": "unlisted"}, True),
    ({"uploadStatus": "uploaded"}, True),
    ({"privacyStatus": "private"}, False),
    ({"embeddable": False}, False),
    ({"uploadStatus": "deleted"}, False),
    ({"uploadStatus": "rejected"}, False),
])
def test_details_leave_out_videos_that_cannot_be_played_here(status, playable):
    assert bool(Api(with_status(**status)).details(FIRST)) is playable


def test_no_ids_make_no_request():
    assert Api().details() == []


def test_key_is_sent_in_a_header_so_it_stays_out_of_logged_urls():
    api = Api(found(FIRST), details(FIRST))
    api.find()
    api.details(FIRST)
    assert all(r.headers["X-Goog-Api-Key"] == "secret-key" for r in api.requests)
    assert all("secret-key" not in str(r.url) for r in api.requests)


@pytest.mark.parametrize("reply", [
    failure(403, "quotaExceeded"),
    failure(403, "dailyLimitExceeded"),
    failure(429, "rateLimitExceeded", "Quota exceeded for quota metric 'Search Queries' and limit 'Search Queries per day'"),
])
def test_used_up_daily_quota_is_reported_without_retrying(reply):
    api = Api(reply)
    with pytest.raises(QuotaExhausted):
        api.find()
    assert len(api.requests) == 1


@pytest.mark.parametrize("reply", [
    failure(503, "backendError"), failure(429, "rateLimitExceeded"), httpx.ConnectError("down")])
def test_temporary_failures_are_retried(reply):
    api = Api(reply, found(FIRST))
    assert len(api.find()) == 1
    assert len(api.waits) == 1


def test_lasting_outage_is_temporary_and_a_bad_key_is_not():
    with pytest.raises(ProviderError) as outage:
        Api(*[failure(503, "backendError")] * 10).find()
    assert outage.value.temporary

    api = Api(failure(400, "badRequest"))
    with pytest.raises(ProviderError) as bad_key:
        api.find()
    assert not bad_key.value.temporary
    assert len(api.requests) == 1

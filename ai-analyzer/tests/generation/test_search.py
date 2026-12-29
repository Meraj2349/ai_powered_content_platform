import pytest

from src.generation.api_client import ApiUnavailable
from src.generation.ports import ProviderError, QuotaExhausted, Video
from src.generation.search import search_videos


class YouTube:
    def __init__(self, finds=(), gone=()):
        self.finds, self.gone, self.queries = list(finds), gone, []

    def find(self, query):
        self.queries.append(query)
        return self.finds

    def details(self, ids):
        return [Video(i, "Title") for i in ids if i not in self.gone]


class Saved:
    def __init__(self, broken=False):
        self.broken, self.searches = broken, {}

    def saved_search(self, query):
        if self.broken:
            raise ApiUnavailable("down")
        return self.searches.get(query, [])

    def save_search(self, query, ids):
        if self.broken:
            raise ApiUnavailable("down")
        self.searches[query] = ids


def ids(videos):
    return [v.id for v in videos]


def test_the_same_search_is_made_only_once():
    youtube, saved = YouTube(["a", "b"]), Saved()
    assert ids(search_videos("Loops", youtube, saved)) == ["a", "b"]
    assert ids(search_videos("Loops", youtube, saved)) == ["a", "b"]
    assert youtube.queries == ["Loops"]


def test_saved_videos_that_are_gone_are_left_out():
    youtube, saved = YouTube(["x"], gone=["a"]), Saved()
    saved.searches["Loops"] = ["a", "b"]
    assert ids(search_videos("Loops", youtube, saved)) == ["b"]
    assert youtube.queries == []


def test_searches_again_when_every_saved_video_is_gone():
    youtube, saved = YouTube(["c"], gone=["a"]), Saved()
    saved.searches["Loops"] = ["a"]
    assert ids(search_videos("Loops", youtube, saved)) == ["c"]
    assert saved.searches["Loops"] == ["c"]


def test_excluded_videos_are_never_returned():
    youtube, saved = YouTube(["a", "c"]), Saved()
    saved.searches["Loops"] = ["a"]
    assert ids(search_videos("Loops", youtube, saved, exclude={"a"})) == ["c"]


def test_finding_nothing_is_not_saved():
    saved = Saved()
    assert search_videos("Loops", YouTube(), saved) == []
    assert saved.searches == {}


def test_works_without_saved_searches():
    assert ids(search_videos("Loops", YouTube(["a"]), Saved(broken=True))) == ["a"]

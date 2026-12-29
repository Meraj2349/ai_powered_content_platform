import re

import pytest

from src.generation.course import choose_video, plan_topics
from src.generation.fake import FakeTextModel, FakeVideoSearch
from src.generation.ports import ProviderError


def test_fake_providers_can_make_a_course():
    model, search = FakeTextModel(), FakeVideoSearch()
    topics = plan_topics("Python", "beginner", model)
    assert len(topics) == 5
    videos = [choose_video(t, "Python", "beginner", search.details(search.find(f"Python {t}")), model).video_id for t in topics]
    assert len(set(videos)) == 5
    assert all(re.fullmatch(r"[\w-]{11}", video) for video in videos)


def test_a_subject_can_ask_for_failure():
    with pytest.raises(ProviderError):
        plan_topics("fail please", "beginner", FakeTextModel())


def test_a_subject_can_ask_for_videos_that_vanish():
    search = FakeVideoSearch()
    first = search.find("vanishing part 1")
    assert len(search.details(first)) == 3
    assert search.details(first) == []
    second = search.find("vanishing part 1")
    assert not set(first) & set(second)
    assert len(search.details(second)) == len(search.details(second)) == 3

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

import json

import pytest

from src.generation.course import choose_video, plan_topics
from src.generation.ports import ProviderError, Video

VIDEOS = [Video(id="aaaaaaaaaaa", title="First"), Video(id="bbbbbbbbbbb", title="Second")]


class Model:
    def __init__(self, reply):
        self.reply, self.prompts = reply, []

    def generate(self, prompt):
        self.prompts.append(prompt)
        if isinstance(self.reply, Exception):
            raise self.reply
        return self.reply


def choose(reply, videos=VIDEOS):
    return choose_video("Loops", "Python", "beginner", videos, Model(reply))


def test_topics_are_read_from_a_numbered_list():
    model = Model("Here you go:\n1. **Variables**\n2) Loops\nnot a topic\n3. ")
    assert plan_topics("Python", "beginner", model) == ["Variables", "Loops"]
    assert "Python" in model.prompts[0]


@pytest.mark.parametrize("level,limit", [("beginner", 15), ("intermediate", 25), ("advanced", 50)])
def test_topics_are_limited_by_level(level, limit):
    reply = "\n".join(f"{n}. Topic {n}" for n in range(1, 80))
    assert len(plan_topics("Python", level, Model(reply))) == limit


def test_a_plan_without_topics_is_a_temporary_failure():
    with pytest.raises(ProviderError) as error:
        plan_topics("Python", "beginner", Model("Sorry, no."))
    assert error.value.temporary


def test_chosen_video_and_reason_are_used():
    choice = choose("```json\n" + json.dumps({"videoNumber": 2, "reason": "Clear"}) + "\n```")
    assert (choice.video_id, choice.reason) == ("bbbbbbbbbbb", "Clear")


@pytest.mark.parametrize("reply", [
    "not json", "{}", '{"videoNumber": 9, "reason": "Invented"}', '{"videoNumber": 0}', '{"videoNumber": "x"}',
    '{"videoNumber": null, "youtubeUrl": "https://invented.example"}', ProviderError("busy", temporary=True),
])
def test_unusable_answer_falls_back_to_the_top_result(reply):
    choice = choose(reply)
    assert choice.video_id == "aaaaaaaaaaa"
    assert "Invented" not in choice.reason


def test_no_videos_means_no_choice_and_no_model_call():
    model = Model("{}")
    assert choose_video("Loops", "Python", "beginner", [], model) is None
    assert model.prompts == []


def test_the_model_is_not_asked_for_things_it_cannot_see():
    model = Model("{}")
    choose_video("Loops", "Python", "beginner", VIDEOS, model)
    assert "subtitle" not in model.prompts[0].lower()
    assert "time" not in model.prompts[0].lower()


def test_the_other_videos_are_kept_as_alternatives():
    videos = [*VIDEOS, Video(id="ccccccccccc", title="Third")]
    model = Model('{"videoNumber": 2, "reason": "Clear"}')
    assert choose_video("Loops", "Python", "beginner", videos, model).alternatives == ("aaaaaaaaaaa", "ccccccccccc")
    fallback = choose_video("Loops", "Python", "beginner", videos, Model("nonsense"))
    assert fallback.alternatives == ("bbbbbbbbbbb", "ccccccccccc")

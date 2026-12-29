"""Which topics a course gets, and in which order."""
import json

import pytest

from src.generation.course import plan_topics
from src.generation.ports import ProviderError


class Model:
    """Answers the first request with a plan and the second with a review of it."""

    def __init__(self, topics, review):
        self.replies = ["\n".join(f"{n}. {topic}" for n, topic in enumerate(topics, 1)), review]
        self.prompts = []

    def generate(self, prompt):
        self.prompts.append(prompt)
        reply = self.replies[len(self.prompts) - 1]
        if isinstance(reply, Exception):
            raise reply
        return reply


def plan(topics, review="{}", **answer):
    model = Model(topics, json.dumps(answer) if answer else review)
    return plan_topics("Python", "beginner", model)


def test_topics_that_differ_only_in_case_spacing_or_punctuation_are_merged():
    assert plan(["For loops", "Lists", "for  Loops!", "For-loops"]) == ["For loops", "Lists"]


@pytest.mark.parametrize("topics", [["C", "C++", "C#"], ["দিন", "দান"], ["Lists", "Lists of lists"]])
def test_different_topics_are_not_merged(topics):
    assert plan(topics) == topics


def test_topics_are_put_in_learning_order():
    assert plan(["Loops", "Variables", "Lists"], order=[2, 1, 3], duplicates=[]) == ["Variables", "Loops", "Lists"]


def test_topics_named_as_duplicates_are_dropped():
    topics = ["Loops", "Variables", "Repeating with loops"]
    assert plan(topics, order=[2, 1], duplicates=[3]) == ["Variables", "Loops"]
    assert plan(topics, order=[2, 3, 1], duplicates=[3]) == ["Variables", "Loops"]


def test_invented_and_repeated_topics_are_ignored():
    assert plan(["Loops", "Variables"], order=[9, 2, 0, -1, "Classes", True, 2, 1], duplicates=[7]) == ["Variables", "Loops"]


def test_a_forgotten_topic_stays_after_the_one_it_followed():
    assert plan(["A", "B", "C", "D"], order=[4, 2, 1], duplicates=[]) == ["D", "B", "C", "A"]
    assert plan(["A", "B", "C"], order=[3, 2], duplicates=[]) == ["A", "C", "B"]


def test_an_answer_that_drops_most_topics_is_ignored():
    assert plan(["A", "B", "C"], order=[1], duplicates=[2, 3]) == ["A", "B", "C"]


@pytest.mark.parametrize("review", [
    "nonsense", "[]", "{broken}", "{}", '{"order": null, "duplicates": 3}', '{"order": [[2], {}]}',
    ProviderError("busy", temporary=True), ProviderError("refused", temporary=False),
])
def test_without_a_usable_review_the_plan_stays_as_it_is(review):
    assert plan(["Loops", "Variables"], review) == ["Loops", "Variables"]


def test_a_single_topic_needs_no_review():
    model = Model(["Loops"], "{}")
    assert plan_topics("Python", "beginner", model) == ["Loops"]
    assert len(model.prompts) == 1


def test_the_limit_applies_after_merging():
    topics = ["Topic 1", "topic 1"] + [f"Topic {n}" for n in range(2, 16)]
    assert len(plan(topics)) == 15

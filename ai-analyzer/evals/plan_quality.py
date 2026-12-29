"""Plans the topics of 20 courses with the real model and reports what came out.

Run it before and after changing the model or a prompt in course.py:
    GEMINI_API_KEY=... python -m evals.plan_quality [--show]
It makes about 40 Gemini requests and no YouTube searches. The numbers don't say
whether an order is good: use --show and read the topics.
"""
import os
import sys
import time

from src.generation.course import MAX_TOPICS, plan_topics
from src.generation.gemini import DEFAULT_MODEL, GeminiTextModel
from src.generation.ports import ProviderError

COURSES = [
    ("Python", "beginner"), ("Python", "advanced"), ("C++", "intermediate"), ("SQL databases", "beginner"),
    ("React", "intermediate"), ("Machine learning", "beginner"), ("Linux command line", "beginner"),
    ("Computer networks", "advanced"), ("Calculus", "intermediate"), ("Statistics", "beginner"),
    ("Organic chemistry", "advanced"), ("Spoken English", "beginner"), ("Bangla grammar", "intermediate"),
    ("World history", "beginner"), ("Personal finance", "beginner"), ("Digital marketing", "intermediate"),
    ("Watercolour painting", "beginner"), ("Guitar", "intermediate"), ("Photography", "advanced"),
    ("Home cooking", "beginner"),
]


class RecordingModel:
    def __init__(self, model):
        self._model = model
        self.answers = []

    def generate(self, prompt):
        self.answers.append(self._model.generate(prompt))
        return self.answers[-1]


def main() -> None:
    model = GeminiTextModel(os.environ["GEMINI_API_KEY"], os.environ.get("GEMINI_MODEL") or DEFAULT_MODEL)
    print(f"{'course':<36}{'planned':>8}{'kept':>6}{'limit':>6}{'moved':>7}{'seconds':>9}")
    for subject, level in COURSES:
        recorder, started = RecordingModel(model), time.monotonic()
        try:
            topics = plan_topics(subject, level, recorder)
        except ProviderError as e:
            print(f"{subject + ', ' + level:<36}failed: {e}")
            continue
        seconds = time.monotonic() - started
        planned = [line for line in recorder.answers[0].splitlines() if line.strip()]
        places = [next((n for n, line in enumerate(planned) if topic in line.replace("**", "")), -1) for topic in topics]
        moved = "yes" if places != sorted(places) else "no"
        print(f"{subject + ', ' + level:<36}{len(planned):>8}{len(topics):>6}{MAX_TOPICS[level]:>6}{moved:>7}{seconds:>9.1f}")
        if "--show" in sys.argv:
            print("".join(f"    {n}. {topic}\n" for n, topic in enumerate(topics, 1)))


if __name__ == "__main__":
    main()

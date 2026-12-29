from datetime import datetime, timedelta, timezone

import pytest

from src.generation.api_client import ApiUnavailable, Job, JobLost, Repair
from src.generation.ports import ProviderError, QuotaExhausted, Video
from src.generation.worker import Worker, next_quota_reset


class Api:
    """The API's side of a job, kept in memory."""

    def __init__(self, topics=None, finished=()):
        self.job = Job("j1", 1, "Python", "beginner", topics, frozenset(finished))
        self.saved, self.events, self.fail_on_topic = {}, [], {}
        self.due, self.checks = [], []
        self.repair, self.repaired = None, []

    def claim(self):
        job, self.job = self.job, None
        return job

    def plan(self, job, topics):
        self.events.append(("plan", topics))

    def save_topic(self, job, position, choice):
        if position in self.fail_on_topic:
            raise self.fail_on_topic[position]
        self.saved[position] = choice and choice.video_id

    def saved_search(self, query):
        return []

    def save_search(self, query, video_ids):
        pass

    def claim_checks(self):
        due, self.due = self.due, []
        return due

    def save_checks(self, checked, playable):
        self.checks.append((checked, playable))

    def claim_repair(self):
        repair, self.repair = self.repair, None
        return repair

    def save_repair(self, repair, choice):
        self.repaired.append((repair.topic_id, choice and choice.video_id))

    def renew(self, job):
        self.events.append("renew")

    def postpone(self, job, until):
        self.events.append(("postpone", until))

    def fail(self, job, temporary):
        self.events.append(("fail", temporary))

    def complete(self, job):
        self.events.append("complete")


class Model:
    def __init__(self, error=None):
        self.error = error

    def generate(self, prompt):
        if self.error:
            raise self.error
        return "1. Variables\n2. Loops\n3. Files" if "curriculum" in prompt else '{"videoNumber": 1, "reason": "Clear"}'


class Search:
    def __init__(self, results=None):
        self.results, self.queries = results or {}, []

    def find(self, query):
        self.queries.append(query)
        result = self.results.get(query, ["aaaaaaaaaaa"])
        if isinstance(result, Exception):
            raise result
        return result

    def details(self, video_ids):
        return [Video(video_id, "Any") for video_id in video_ids]


def run(api, model=None, search=None, **options):
    return Worker(api, model or Model(), search or Search(), **options).process_next()


TOPICS = ["Variables", "Loops", "Files"]


def test_only_plans_a_new_course_so_the_learner_can_review_it():
    api, search = Api(), Search()
    assert run(api, search=search) is True
    assert api.events == [("plan", TOPICS)]
    assert search.queries == []


def test_finds_a_video_for_every_approved_topic_with_one_search_each():
    api, search = Api(TOPICS), Search({"Python Loops": []})
    assert run(api, search=search) is True
    assert api.events == ["complete"]
    assert api.saved == {0: "aaaaaaaaaaa", 1: None, 2: "aaaaaaaaaaa"}
    assert search.queries == ["Python Variables", "Python Loops", "Python Files"]


def test_continues_after_the_saved_topics_without_repeating_work():
    api, search = Api(["Variables", "Loops", "Files"], finished=[0, 1]), Search()
    run(api, model=Model(), search=search)
    assert search.queries == ["Python Files"]
    assert api.events == ["complete"]


def test_nothing_to_do():
    api = Api()
    api.job = None
    assert run(api) is False


def test_waits_for_tomorrow_when_the_quota_is_used_up():
    api = Api(TOPICS)
    now = datetime(2026, 1, 1, 20, tzinfo=timezone.utc)
    run(api, search=Search({"Python Loops": QuotaExhausted()}), now=lambda: now)
    assert api.saved == {0: "aaaaaaaaaaa"}
    assert api.events[-1] == ("postpone", next_quota_reset(now))


@pytest.mark.parametrize("now,reset", [
    ("2026-01-01T20:00", "2026-01-02T08:01"),  # winter: UTC-8
    ("2026-01-01T07:59", "2026-01-01T08:01"),
    ("2026-07-01T20:00", "2026-07-02T07:01"),  # summer: UTC-7
])
def test_quota_resets_at_midnight_pacific_time(now, reset):
    parse = lambda text: datetime.fromisoformat(text).replace(tzinfo=timezone.utc)
    assert next_quota_reset(parse(now)) == parse(reset)


@pytest.mark.parametrize("error,temporary", [
    (ProviderError("busy", temporary=True), True),
    (ProviderError("bad key", temporary=False), False),
    (RuntimeError("a bug"), True),
])
def test_failures_are_reported(error, temporary):
    api = Api()
    run(api, model=Model(error))
    assert api.events == [("fail", temporary)]


@pytest.mark.parametrize("error", [JobLost(), ApiUnavailable("down")])
def test_leaves_the_job_alone_when_it_is_lost_or_the_api_is_gone(error):
    api = Api(TOPICS)
    api.fail_on_topic = {1: error}
    run(api)
    assert api.saved == {0: "aaaaaaaaaaa"}
    assert api.events == []


def test_the_claim_is_renewed_during_slow_work():
    import time

    class SlowSearch(Search):
        def find(self, query):
            time.sleep(0.05)
            return super().find(query)

    api = Api(TOPICS)
    run(api, search=SlowSearch(), renew_every=0.01)
    assert "renew" in api.events
    count = len(api.events)
    time.sleep(0.05)
    assert len(api.events) == count  # and no longer afterwards


class IdleApi(Api):
    """Has no course to generate, but videos to check."""

    def __init__(self, *due):
        super().__init__()
        self.job, self.due = None, list(due)


class Details:
    def __init__(self, result):
        self.result, self.calls = result, 0

    def details(self, video_ids):
        self.calls += 1
        if isinstance(self.result, Exception):
            raise self.result
        return [Video(i, "Any") for i in video_ids if i in self.result]


def test_checks_videos_when_there_is_no_course_to_generate():
    api = IdleApi("a", "b")
    assert run(api, search=Details(["a"])) is True
    assert api.checks == [(["a", "b"], ["a"])]


def test_courses_come_before_checks():
    api = Api(TOPICS)
    api.due = ["a"]
    run(api)
    assert api.events[-1] == "complete"
    assert api.checks == []


@pytest.mark.parametrize("error,pause", [
    (ProviderError("down", temporary=True), timedelta(minutes=10)),
    (QuotaExhausted(), timedelta(hours=12, minutes=1)),
])
def test_a_failed_check_marks_nothing_and_pauses_checking(error, pause):
    now = datetime(2026, 1, 1, 20, tzinfo=timezone.utc)
    api, youtube = IdleApi("a"), Details(error)
    worker = Worker(api, Model(), youtube, now=lambda: now)
    assert worker.process_next() is False
    assert api.checks == []
    api.due = ["a"]
    now += pause - timedelta(seconds=1)
    assert worker.process_next() is False
    assert youtube.calls == 1
    now += timedelta(seconds=1)
    worker.process_next()
    assert youtube.calls == 2


REPAIR = Repair("t1", "Python", "beginner", "Loops", frozenset({"a"}))


@pytest.mark.parametrize("found,chosen", [(["a", "b"], "b"), (["a"], None), ([], None)])
def test_replaces_the_video_of_a_topic(found, chosen):
    api, search = IdleApi(), Search({"Python Loops": found})
    api.repair = REPAIR
    assert run(api, search=search) is True
    assert search.queries == ["Python Loops"]
    assert api.repaired == [("t1", chosen)]


def test_a_repair_waits_when_the_quota_is_used_up():
    api = IdleApi()
    api.repair = REPAIR
    assert run(api, search=Search({"Python Loops": QuotaExhausted()})) is False
    assert api.repaired == []

"""Takes jobs from the API and generates the courses, one at a time.

A new job only has its topics planned. It comes back for the videos once the
learner has approved the topics.

Every finished topic is saved right away. If this process dies, its claim on the
job runs out and the next attempt continues with the topics that are missing.
"""
import threading
from contextlib import contextmanager
from datetime import datetime, time, timedelta, timezone
from typing import Callable, Iterator
from zoneinfo import ZoneInfo

from src.generation.api_client import ApiUnavailable, GenerationApi, Job, JobLost
from src.generation.course import choose_video, plan_topics
from src.generation.ports import ProviderError, QuotaExhausted, TextModel, VideoSearch
from src.generation.search import search_videos

RENEW_EVERY_SECONDS = 30  # a claim lasts 2 minutes
IDLE_SECONDS = 5
OUTAGE_SECONDS = 30
UPKEEP_PAUSE = timedelta(minutes=10)  # after a failure
YOUTUBE_TIME = ZoneInfo("America/Los_Angeles")


def next_quota_reset(now: datetime) -> datetime:
    """YouTube's daily quota starts anew at midnight Pacific time. One minute is added for clock differences."""
    tomorrow = now.astimezone(YOUTUBE_TIME).date() + timedelta(days=1)
    return datetime.combine(tomorrow, time(0, 1), YOUTUBE_TIME).astimezone(timezone.utc)


class Worker:
    def __init__(self, api: GenerationApi, model: TextModel, search: VideoSearch,
                 now: Callable[[], datetime] = lambda: datetime.now(timezone.utc),
                 renew_every: float = RENEW_EVERY_SECONDS):
        self._api = api
        self._model = model
        self._search = search
        self._now = now
        self._renew_every = renew_every
        self._upkeep_after = datetime.min.replace(tzinfo=timezone.utc)

    def run(self, stop: threading.Event) -> None:
        while not stop.is_set():
            try:
                wait = 0 if self.process_next() else IDLE_SECONDS
            except ApiUnavailable as e:
                print(f"⚠️ {e}")
                wait = OUTAGE_SECONDS
            except Exception as e:  # the loop must outlive any single job
                print(f"❌ Unexpected worker error: {e!r}")
                wait = OUTAGE_SECONDS
            stop.wait(wait)

    def process_next(self) -> bool:
        """Work on one course or, if there is none, look after existing ones. Returns False if there was nothing to do."""
        job = self._api.claim()
        if job is None:
            return self._now() >= self._upkeep_after and self._do_upkeep()
        print(f"🛠️ Job {job.id}, attempt {job.attempt}: {len(job.finished)} topics already done")
        try:
            with self._keep_claim(job):
                self._generate(job)
        except JobLost:
            print(f"⚠️ Job {job.id} now belongs to another attempt or was deleted")
        except ApiUnavailable as e:
            print(f"⚠️ Leaving job {job.id} for a later attempt: {e}")
        return True

    def _do_upkeep(self) -> bool:
        try:
            return self._check_videos() or self._replace_video()
        except QuotaExhausted:
            self._upkeep_after = next_quota_reset(self._now())
        except ProviderError as e:
            print(f"⚠️ Upkeep failed: {e}")
            self._upkeep_after = self._now() + UPKEEP_PAUSE
        return False

    def _check_videos(self) -> bool:
        checked = self._api.claim_checks()
        if not checked:
            return False
        playable = [video.id for video in self._search.details(checked)]
        self._api.save_checks(checked, playable)
        print(f"🔎 Checked {len(checked)} videos, {len(checked) - len(playable)} can't be played")
        return True

    def _replace_video(self) -> bool:
        repair = self._api.claim_repair()
        if repair is None:
            return False
        videos = search_videos(f"{repair.subject} {repair.topic}", self._search, self._api, exclude=repair.excluded)
        choice = choose_video(repair.topic, repair.subject, repair.level, videos, self._model)
        self._api.save_repair(repair, choice)
        print(f"🔧 {'Replaced the video' if choice else 'Found no new video'} for topic {repair.topic_id}")
        return True

    def _generate(self, job: Job) -> None:
        try:
            if job.topics is None:
                self._api.plan(job, plan_topics(job.subject, job.level, self._model))
                print(f"📝 Job {job.id} is planned and waits for the learner")
                return  # it can be claimed again once the learner has approved the topics
            for position, topic in enumerate(job.topics):
                if position in job.finished:
                    continue
                videos = search_videos(f"{job.subject} {topic}", self._search, self._api)
                self._api.save_topic(job, position, choose_video(topic, job.subject, job.level, videos, self._model))
            self._api.complete(job)
            print(f"✅ Job {job.id} finished")
        except QuotaExhausted:
            until = next_quota_reset(self._now())
            print(f"⏳ Out of video searches, job {job.id} continues at {until}")
            self._api.postpone(job, until)
        except ProviderError as e:
            print(f"❌ Job {job.id}: {e}")
            self._api.fail(job, e.temporary)
        except (JobLost, ApiUnavailable):
            raise
        except Exception as e:
            print(f"❌ Job {job.id}, unexpected error: {e!r}")
            self._api.fail(job, temporary=True)

    @contextmanager
    def _keep_claim(self, job: Job) -> Iterator[None]:
        """Renew the claim in the background, since a single slow call can outlast it."""
        done = threading.Event()

        def renew() -> None:
            while not done.wait(self._renew_every):
                try:
                    self._api.renew(job)
                except (JobLost, ApiUnavailable):
                    pass  # the next save reports it

        thread = threading.Thread(target=renew, daemon=True)
        thread.start()
        try:
            yield
        finally:
            done.set()
            thread.join(timeout=5)

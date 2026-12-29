import time
from typing import Callable, TypeVar

from src.generation.ports import ProviderError, QuotaExhausted

T = TypeVar("T")

MAX_ATTEMPTS = 4
FIRST_WAIT_SECONDS = 2


def with_retries(call: Callable[[], T], sleep: Callable[[float], None] = time.sleep) -> T:
    """Repeat a call that fails temporarily, waiting twice as long each time."""
    for attempt in range(1, MAX_ATTEMPTS + 1):
        try:
            return call()
        except QuotaExhausted:
            raise
        except ProviderError as e:
            if not e.temporary or attempt == MAX_ATTEMPTS:
                raise
            sleep(FIRST_WAIT_SECONDS * 2 ** (attempt - 1))
    raise AssertionError("unreachable")

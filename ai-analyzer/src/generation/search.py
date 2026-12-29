"""Finding videos while spending as few YouTube searches as possible."""
from typing import AbstractSet, List, Protocol

from src.generation.api_client import ApiUnavailable
from src.generation.ports import Video, VideoSearch


class SavedSearches(Protocol):
    def saved_search(self, query: str) -> List[str]:
        """The video IDs an earlier search found, or none."""

    def save_search(self, query: str, video_ids: List[str]) -> None:
        """Remember what a search found."""


def search_videos(query: str, youtube: VideoSearch, saved: SavedSearches,
                  exclude: AbstractSet[str] = frozenset()) -> List[Video]:
    """Playable videos, best match first. Only searches YouTube if no earlier result can be used."""
    videos = _usable(_saved(query, saved), youtube, exclude)
    if videos:
        return videos
    found = youtube.find(query)
    if found:
        try:
            saved.save_search(query, found)
        except ApiUnavailable as e:
            print(f"⚠️ Search not saved: {e}")
    return _usable(found, youtube, exclude)


def _saved(query: str, saved: SavedSearches) -> List[str]:
    try:
        return saved.saved_search(query)
    except ApiUnavailable as e:
        print(f"⚠️ Saved searches can't be read: {e}")
        return []


def _usable(video_ids: List[str], youtube: VideoSearch, exclude: AbstractSet[str]) -> List[Video]:
    return youtube.details([video_id for video_id in video_ids if video_id not in exclude])

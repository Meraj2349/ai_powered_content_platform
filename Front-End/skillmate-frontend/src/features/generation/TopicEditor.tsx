import {
  ArrowDownIcon,
  ArrowUpIcon,
  PlusIcon,
  TrashIcon,
} from "@heroicons/react/24/outline";
import React, { useRef } from "react";
import { newDraft, type TopicDraft } from "./topicDraft";

const iconButton =
  "p-2 rounded text-gray-500 hover:bg-gray-100 focus:outline-none focus:ring-2 focus:ring-blue-500 disabled:opacity-30";

/** Rename, reorder, add and remove topics. Meant to be used inside a form. */
export const TopicEditor: React.FC<{
  topics: TopicDraft[];
  max: number;
  /** Whether a link to a video can be given for new topics. */
  withLinks?: boolean;
  onChange: (topics: TopicDraft[]) => void;
}> = ({ topics, max, withLinks, onChange }) => {
  const focusOn = useRef<string | null>(null);

  const change = (key: string, fields: Partial<TopicDraft>) =>
    onChange(topics.map((topic) => (topic.key === key ? { ...topic, ...fields } : topic)));

  const move = (from: number, to: number) => {
    if (to < 0 || to >= topics.length) return;
    const moved = [...topics];
    moved.splice(to, 0, ...moved.splice(from, 1));
    onChange(moved);
  };

  const add = () => {
    const topic = newDraft();
    focusOn.current = topic.key;
    onChange([...topics, topic]);
  };

  return (
    <>
      <ol className="space-y-2">
        {topics.map((topic, index) => {
          const label = topic.name.trim() || `topic ${index + 1}`;
          return (
            <li key={topic.key} className="flex flex-wrap items-center gap-1">
              <span className="w-7 text-right text-sm text-gray-500" aria-hidden="true">
                {index + 1}.
              </span>
              <input
                aria-label={`Topic ${index + 1}`}
                ref={(input) => {
                  if (input && focusOn.current === topic.key) {
                    focusOn.current = null;
                    input.focus();
                  }
                }}
                value={topic.name}
                required
                maxLength={300}
                onChange={(e) => change(topic.key, { name: e.target.value })}
                // Enter would submit the whole list
                onKeyDown={(e) => e.key === "Enter" && e.preventDefault()}
                className="flex-1 min-w-0 px-3 py-2 border border-gray-300 rounded-md text-gray-900 focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
              {/* Not disabled at the ends of the list, because that would lose the keyboard focus */}
              <button
                type="button"
                aria-label={`Move ${label} up`}
                aria-disabled={index === 0}
                onClick={() => move(index, index - 1)}
                className={`${iconButton} aria-disabled:opacity-30`}
              >
                <ArrowUpIcon className="h-4 w-4" />
              </button>
              <button
                type="button"
                aria-label={`Move ${label} down`}
                aria-disabled={index === topics.length - 1}
                onClick={() => move(index, index + 1)}
                className={`${iconButton} aria-disabled:opacity-30`}
              >
                <ArrowDownIcon className="h-4 w-4" />
              </button>
              <button
                type="button"
                aria-label={`Remove ${label}`}
                disabled={topics.length === 1}
                onClick={() => {
                  focusOn.current = (topics[index + 1] ?? topics[index - 1]).key;
                  onChange(topics.filter(({ key }) => key !== topic.key));
                }}
                className={iconButton}
              >
                <TrashIcon className="h-4 w-4" />
              </button>
              {withLinks && !topic.id && (
                <input
                  aria-label={`YouTube link for topic ${index + 1} (optional)`}
                  placeholder="YouTube link (optional; otherwise we'll look for a video)"
                  value={topic.videoUrl ?? ""}
                  maxLength={500}
                  onChange={(e) => change(topic.key, { videoUrl: e.target.value })}
                  onKeyDown={(e) => e.key === "Enter" && e.preventDefault()}
                  className="basis-full ml-8 px-3 py-2 border border-gray-300 rounded-md text-sm text-gray-900 focus:outline-none focus:ring-2 focus:ring-blue-500"
                />
              )}
            </li>
          );
        })}
      </ol>
      <div className="flex items-center gap-3 mt-4 ml-8">
        <button type="button" onClick={add} disabled={topics.length >= max} className="btn-secondary flex items-center">
          <PlusIcon className="h-4 w-4 mr-1" />
          Add a topic
        </button>
        <span className="text-sm text-gray-500">
          {topics.length} of at most {max}
        </span>
      </div>
    </>
  );
};

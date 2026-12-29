/** A topic while the learner edits it. The key stays the same when its name or place changes. */
export interface TopicDraft {
  key: string;
  name: string;
  /** Set if the topic is already part of the course. */
  id?: string;
  /** The video of a new topic. */
  videoUrl?: string;
}

let lastKey = 0;
export const newDraft = (name = "", id?: string): TopicDraft => ({ key: `topic-${++lastKey}`, name, id });

/** A topic while the learner edits it. The key stays the same when its name or place changes. */
export interface TopicDraft {
  key: string;
  name: string;
}

let lastKey = 0;
export const newDraft = (name = ""): TopicDraft => ({ key: `new-${++lastKey}`, name });

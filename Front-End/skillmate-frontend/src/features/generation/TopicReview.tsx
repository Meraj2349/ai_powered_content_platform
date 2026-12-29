import React, { useState } from "react";
import { Alert, Card } from "../../components/ui";
import type { GenerationJob } from "../../services/api";
import { courseAPI, errorMessage } from "../../services/api";
import { newDraft } from "./topicDraft";
import { TopicEditor } from "./TopicEditor";

/** Shows the planned topics, which the learner can change before videos are searched. */
export const TopicReview: React.FC<{
  job: GenerationJob;
  onApproved: () => void;
  onCancelled: () => void;
}> = ({ job, onApproved, onCancelled }) => {
  const [topics, setTopics] = useState(() => (job.topics ?? []).map((name) => newDraft(name)));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const run = async (request: () => Promise<unknown>, done: () => void) => {
    setBusy(true);
    setError("");
    try {
      await request();
      done();
    } catch (err) {
      setError(errorMessage(err, "That didn't work. Please try again."));
      setBusy(false);
    }
  };

  return (
    <div className="max-w-3xl mx-auto">
      <Card title="Review the topics">
        <p className="text-gray-600 mb-6">
          This is the plan for your {job.difficulty} course on {job.subject}. Change
          what you like, then we'll look for a video for each topic.
        </p>
        <Alert>{error}</Alert>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            run(() => courseAPI.approveTopics(job.id, topics.map(({ name }) => name)), onApproved);
          }}
        >
          <TopicEditor topics={topics} max={job.maxTopics ?? 50} onChange={setTopics} />
          <div className="flex justify-end gap-3 mt-8">
            <button
              type="button"
              disabled={busy}
              onClick={() => run(() => courseAPI.cancelGeneration(job.id), onCancelled)}
              className="btn-secondary"
            >
              Start over
            </button>
            <button type="submit" disabled={busy} className="btn-primary">
              Find videos
            </button>
          </div>
        </form>
      </Card>
    </div>
  );
};

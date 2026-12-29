import React, { useEffect, useState } from "react";
import { Link, Navigate, useNavigate, useParams } from "react-router-dom";
import { Alert, Card, Field, Spinner } from "../components/ui";
import { newDraft, type TopicDraft } from "../features/generation/topicDraft";
import { TopicEditor } from "../features/generation/TopicEditor";
import type { Course, CourseAccess } from "../services/api";
import { courseAPI, errorMessage } from "../services/api";

/** Changes the title and topics of a course the learner created. */
export const EditCoursePage: React.FC = () => {
  const { id = "" } = useParams();
  const navigate = useNavigate();
  const [course, setCourse] = useState<Course | null>(null);
  const [access, setAccess] = useState<CourseAccess | null>(null);
  const [title, setTitle] = useState("");
  const [topics, setTopics] = useState<TopicDraft[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    courseAPI
      .getById(id)
      .then(({ data }) => {
        if (!active) return;
        setCourse(data.coursePath);
        setAccess(data.access);
        setTitle(data.coursePath.title);
        setTopics(data.topics.map((topic) => newDraft(topic.name, topic.id)));
      })
      .catch((err) => {
        if (active) setError(errorMessage(err, "Failed to load the course"));
      });
    return () => {
      active = false;
    };
  }, [id]);

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      await courseAPI.saveOutline(id, {
        title,
        revision: course?.revision ?? 0,
        topics: topics.map((topic) => ({
          id: topic.id,
          name: topic.name,
          videoUrl: topic.videoUrl?.trim() || undefined,
        })),
      });
      navigate(`/courses/${id}`);
    } catch (err) {
      setError(errorMessage(err, "Failed to save the course"));
      setBusy(false);
    }
  };

  if (!course || !access) return error ? <Alert>{error}</Alert> : <Spinner />;
  if (!access.editable) return <Navigate to={`/courses/${id}`} replace />;

  return (
    <div className="max-w-3xl mx-auto">
      <Card title="Edit course">
        <p className="text-gray-600 mb-6">
          Your progress is kept. If you add a topic without a link, we'll look for a
          video, which can take a day or more.
        </p>
        <form onSubmit={save} className="space-y-6">
          <Field
            id="title"
            label="Title"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            maxLength={250}
            required
          />
          <TopicEditor topics={topics} max={access.maxTopics} withLinks onChange={setTopics} />
          <Alert>{error}</Alert>
          <div className="flex justify-end gap-3">
            <Link to={`/courses/${id}`} className="btn-secondary">
              Cancel
            </Link>
            <button type="submit" disabled={busy} className="btn-primary">
              Save changes
            </button>
          </div>
        </form>
      </Card>
    </div>
  );
};

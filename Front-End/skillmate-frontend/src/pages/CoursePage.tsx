import { CheckCircleIcon } from "@heroicons/react/24/solid";
import React, { useCallback, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { Alert, Card, LevelBadge, ProgressBar, Spinner } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import type { Course, CourseAccess, Progress, Review, Topic } from "../services/api";
import { courseAPI, errorMessage, newRequestKey } from "../services/api";
import { youtubeEmbedUrl } from "../services/youtube";

export const CoursePage: React.FC = () => {
  const { id = "" } = useParams();
  return <CourseView key={id} id={id} />;
};

const CourseView: React.FC<{ id: string }> = ({ id }) => {
  // Passed along right after the course was generated
  const skippedTopics: string[] = useLocation().state?.skippedTopics ?? [];
  const navigate = useNavigate();
  const [course, setCourse] = useState<Course | null>(null);
  const [access, setAccess] = useState<CourseAccess>({ owner: false, editable: false, maxTopics: 0 });
  const [copyKey] = useState(newRequestKey);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [progress, setProgress] = useState<Progress | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    try {
      const [courseResponse, progressResponse] = await Promise.all([
        courseAPI.getById(id),
        // 404 just means the user isn't enrolled
        courseAPI.getProgress(id).catch((err) => {
          if (err.response?.status === 404) return null;
          throw err;
        }),
      ]);
      setCourse(courseResponse.data.coursePath);
      setTopics(courseResponse.data.topics);
      setAccess(courseResponse.data.access);
      setProgress(progressResponse?.data.progress ?? null);
    } catch (err) {
      setError(errorMessage(err, "Failed to load the course"));
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  const covered = new Set(
    progress?.progress.filter((p) => p.covered).map((p) => p.topicId)
  );
  // Open the first unfinished topic until the user picks one
  const selected =
    topics.find((topic) => topic.id === selectedId) ??
    topics.find((topic) => !covered.has(topic.id)) ??
    topics[0];

  const run = async (action: () => Promise<void>, fallback: string) => {
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (err) {
      setError(errorMessage(err, fallback));
    } finally {
      setBusy(false);
    }
  };

  const enroll = () =>
    run(async () => {
      await courseAPI.enroll(id);
      await load();
    }, "Failed to enroll");

  const copyAndEdit = () =>
    run(async () => {
      const { data } = await courseAPI.copy(id, copyKey);
      navigate(`/courses/${data.coursePathId}/edit`);
    }, "Failed to copy the course");

  const setPublished = (published: boolean) =>
    run(async () => {
      await courseAPI.setPublished(id, published);
      setCourse((current) => current && { ...current, published });
    }, "Failed to change who can see the course");

  const toggle = (topic: Topic) =>
    run(async () => {
      if (!progress) return;
      const { data } = await courseAPI.toggleTopic(progress.id, topic.id);
      setSelectedId(topic.id);
      setProgress({
        ...progress,
        readiness: data.data.newReadiness,
        progress: progress.progress.map((entry) =>
          entry.topicId === topic.id
            ? { ...entry, covered: data.data.isCovered }
            : entry
        ),
      });
    }, "Failed to update progress");

  const tryAnotherVideo = (topic: Topic) =>
    run(async () => {
      if (!progress) return;
      const { videoId, videoIds } = topic;
      const next = videoIds[(videoIds.indexOf(videoId ?? "") + 1) % videoIds.length];
      await courseAPI.chooseVideo(progress.id, topic.id, next);
      setSelectedId(topic.id);
      setTopics((all) => all.map((t) => (t.id === topic.id ? { ...t, videoId: next } : t)));
    }, "Failed to switch the video");

  const isPrivate = course?.published === false;

  if (!course) return error ? <Alert>{error}</Alert> : <Spinner />;

  return (
    <>
      <Card>
        <div className="flex flex-wrap items-start justify-between gap-4 mb-2">
          <h1 className="text-3xl font-bold text-gray-900 break-words min-w-0">
            {course.title}
          </h1>
          <LevelBadge level={course.targetLevel} />
        </div>
        <p className="text-gray-600">{course.description}</p>
        <p className="text-sm text-gray-500 mt-2 mb-4">
          {course.createdBy && `By ${course.createdBy} · `}
          {new Date(course.createdAt).toLocaleDateString()}
          {!!course.reviews?.length &&
            !!course.averageRating &&
            ` · ★ ${course.averageRating.toFixed(1)} (${course.reviews.length})`}
          {course.originalAuthor && ` · Based on a course by ${course.originalAuthor}`}
        </p>
        {isPrivate && access.owner && (
          <p className="text-sm text-gray-600 mb-4">
            Only you can see this course until you publish it.
          </p>
        )}
        {progress ? (
          <ProgressBar value={progress.readiness} label="Your progress" />
        ) : (
          <button onClick={enroll} disabled={busy} className="btn-primary">
            Enroll to track progress
          </button>
        )}
        <div className="flex flex-wrap gap-2 mt-4">
          {access.editable ? (
            <Link to={`/courses/${id}/edit`} className="btn-secondary">
              Edit course
            </Link>
          ) : (
            <button onClick={copyAndEdit} disabled={busy} className="btn-secondary">
              Copy and edit
            </button>
          )}
          {access.owner && (isPrivate || access.editable) && (
            <button onClick={() => setPublished(isPrivate)} disabled={busy} className="btn-secondary">
              {isPrivate ? "Publish" : "Make private"}
            </button>
          )}
        </div>
      </Card>
      <Alert>{error}</Alert>
      {skippedTopics.length > 0 && (
        <p className="mb-6 bg-yellow-50 border border-yellow-200 text-yellow-800 px-4 py-3 rounded">
          No suitable video was found for: {skippedTopics.join(", ")}.
        </p>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 min-w-0">
          {selected ? (
            <TopicView
              key={selected.id}
              topic={selected}
              covered={covered.has(selected.id)}
              onToggle={progress ? () => toggle(selected) : undefined}
              onTryAnother={
                progress && selected.videoIds.length > 1
                  ? () => tryAnotherVideo(selected)
                  : undefined
              }
              busy={busy}
            />
          ) : (
            <Card>This course has no topics.</Card>
          )}
          <Reviews course={course} canReview={!!progress} onAdded={load} />
        </div>

        <nav aria-label="Topics" className="lg:order-none -order-1">
          <Card title={`Topics (${topics.length})`}>
            <ol className="space-y-1 max-h-[32rem] overflow-y-auto">
              {topics.map((topic, index) => (
                <li key={topic.id}>
                  <button
                    onClick={() => setSelectedId(topic.id)}
                    aria-current={topic.id === selected?.id}
                    className={`w-full flex items-start gap-3 text-left px-3 py-2 rounded-md text-sm ${
                      topic.id === selected?.id
                        ? "bg-blue-50 text-blue-700 font-medium"
                        : "text-gray-700 hover:bg-gray-50"
                    }`}
                  >
                    {covered.has(topic.id) ? (
                      <CheckCircleIcon
                        aria-label="Completed"
                        className="h-5 w-5 text-green-600 flex-shrink-0"
                      />
                    ) : (
                      <span className="w-5 text-center text-gray-500 flex-shrink-0">
                        {index + 1}
                      </span>
                    )}
                    {topic.name}
                  </button>
                </li>
              ))}
            </ol>
          </Card>
        </nav>
      </div>
    </>
  );
};

const TopicView: React.FC<{
  topic: Topic;
  covered: boolean;
  onToggle?: () => void;
  onTryAnother?: () => void;
  busy: boolean;
}> = ({ topic, covered, onToggle, onTryAnother, busy }) => {
  const embedUrl = youtubeEmbedUrl(topic);
  const isMainVideo = !!topic.videoId && !!topic.videoInfo?.youtubeUrl?.includes(topic.videoId);
  return (
    <Card title={topic.name}>
      {embedUrl ? (
        <iframe
          src={embedUrl}
          title={topic.videoInfo?.title || topic.name}
          className="w-full aspect-video rounded-lg mb-4"
          allow="accelerometer; encrypted-media; gyroscope; picture-in-picture"
          referrerPolicy="strict-origin-when-cross-origin"
          allowFullScreen
        />
      ) : (
        <p className="text-gray-500 mb-4">
          {topic.searching
            ? "We're looking for a video. This can take a day or more."
            : "No video is available for this topic."}
        </p>
      )}
      {isMainVideo && topic.videoInfo?.title && (
        <p className="font-medium text-gray-900">{topic.videoInfo.title}</p>
      )}
      {isMainVideo && topic.videoReason && (
        <p className="text-gray-600 mt-1">
          <span className="font-medium">Why this video:</span> {topic.videoReason}
        </p>
      )}
      {topic.description && <p className="text-gray-600 mt-1">{topic.description}</p>}
      <div className="flex flex-wrap items-center gap-2 mt-4">
        {onToggle && (
          <button
            onClick={onToggle}
            disabled={busy}
            className={covered ? "btn-secondary" : "btn-primary"}
          >
            {covered ? "Mark as not done" : "Mark as done"}
          </button>
        )}
        {onTryAnother && (
          <button onClick={onTryAnother} disabled={busy} className="btn-secondary">
            Try another video
          </button>
        )}
        {!!topic.estimatedTimeMin && (
          <span className="text-sm text-gray-500">
            about {topic.estimatedTimeMin} min
          </span>
        )}
        {topic.tags?.map((tag) => (
          <span
            key={tag}
            className="px-2 py-1 rounded-full text-xs bg-gray-100 text-gray-700"
          >
            {tag}
          </span>
        ))}
      </div>
    </Card>
  );
};

const Reviews: React.FC<{
  course: Course;
  canReview: boolean;
  onAdded: () => Promise<void>;
}> = ({ course, canReview, onAdded }) => {
  const { user } = useAuth();
  const [rating, setRating] = useState(5);
  const [comment, setComment] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const reviews: Review[] = course.reviews ?? [];
  const reviewed = reviews.some((review) => review.reviewerId === user?.id);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      await courseAPI.addReview(course.id, rating, comment.trim());
      await onAdded();
    } catch (err) {
      setError(errorMessage(err, "Failed to add your review"));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card title="Reviews">
      <Alert>{error}</Alert>
      {canReview && !reviewed && (
        <form onSubmit={submit} className="mb-6 space-y-3">
          <label className="block text-sm font-medium text-gray-700">
            Rating
            <select
              value={rating}
              onChange={(e) => setRating(Number(e.target.value))}
              className="mt-1 block px-3 py-2 border border-gray-300 rounded-md bg-white"
            >
              {[5, 4, 3, 2, 1].map((value) => (
                <option key={value} value={value}>
                  {"★".repeat(value)} {value}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm font-medium text-gray-700">
            Comment (optional)
            <textarea
              value={comment}
              onChange={(e) => setComment(e.target.value)}
              maxLength={1000}
              rows={3}
              className="mt-1 block w-full px-3 py-2 border border-gray-300 rounded-md bg-white"
            />
          </label>
          <button type="submit" disabled={busy} className="btn-primary">
            Submit review
          </button>
        </form>
      )}
      {reviews.length ? (
        <ul className="divide-y divide-gray-200">
          {reviews.map((review) => (
            <li key={review.reviewerId} className="py-3">
              <p className="text-sm">
                <span className="font-medium text-gray-900">
                  {review.reviewerName}
                </span>{" "}
                <span
                  className="text-yellow-600"
                  aria-label={`${review.rating} out of 5`}
                >
                  {"★".repeat(review.rating)}
                </span>
              </p>
              {review.comment && (
                <p className="text-gray-600 break-words">{review.comment}</p>
              )}
            </li>
          ))}
        </ul>
      ) : (
        <p className="text-gray-600">No reviews yet.</p>
      )}
    </Card>
  );
};

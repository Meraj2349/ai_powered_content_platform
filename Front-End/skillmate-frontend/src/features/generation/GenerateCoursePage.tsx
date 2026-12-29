import {
  AcademicCapIcon,
  InformationCircleIcon,
  SparklesIcon,
} from "@heroicons/react/24/outline";
import axios from "axios";
import React, { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { CourseGrid } from "../../components/CourseCard";
import { Card, ProgressBar, Spinner } from "../../components/ui";
import type { CourseSummary, GenerationJob } from "../../services/api";
import { courseAPI, errorMessage } from "../../services/api";
import { TopicReview } from "./TopicReview";

const POLL_INTERVAL_MS = 4000;
const STORAGE_KEY = "generationRequest";

/** Remembers the running request, so leaving or reloading the page doesn't lose it. */
export const GenerateCoursePage: React.FC = () => {
  const navigate = useNavigate();
  const [requestId, setRequestId] = useState(() =>
    localStorage.getItem(STORAGE_KEY)
  );
  const [error, setError] = useState("");
  const [searching, setSearching] = useState(!requestId);

  const start = (id: string) => {
    localStorage.setItem(STORAGE_KEY, id);
    setError("");
    setRequestId(id);
  };

  const reset = (message = "") => {
    localStorage.removeItem(STORAGE_KEY);
    setError(message);
    setRequestId(null);
  };

  // The learner may have started a course on another device
  useEffect(() => {
    if (!searching) return;
    let active = true;
    courseAPI
      .getCurrentGeneration()
      .then(({ data }) => {
        if (active && data.job) start(data.job.id);
      })
      .catch(() => {}) // the form still works without it
      .finally(() => {
        if (active) setSearching(false);
      });
    return () => {
      active = false;
    };
  }, [searching]);

  if (searching) return <Spinner />;
  if (!requestId) {
    return (
      <GenerateForm
        initialError={error}
        onStarted={start}
      />
    );
  }
  return (
    <GenerationProgress
      requestId={requestId}
      onCompleted={(courseId, skippedTopics) => {
        localStorage.removeItem(STORAGE_KEY);
        navigate(`/courses/${courseId}`, { replace: true, state: { skippedTopics } });
      }}
      onEnded={reset}
    />
  );
};

const GenerationProgress: React.FC<{
  requestId: string;
  onCompleted: (courseId: string, skippedTopics: string[]) => void;
  /** Called without a message if the learner ended it here. */
  onEnded: (message?: string) => void;
}> = ({ requestId, onCompleted, onEnded }) => {
  const [job, setJob] = useState<GenerationJob | null>(null);
  const [polls, setPolls] = useState(0);

  // Each run schedules exactly one status check; finishing it triggers the next
  useEffect(() => {
    let active = true;
    const timer = setTimeout(
      async () => {
        try {
          const { data } = await courseAPI.getGenerationStatus(requestId);
          if (!active) return;
          if (data.job.status === "COMPLETED" && data.job.coursePathId) {
            onCompleted(data.job.coursePathId, data.job.skippedTopics ?? []);
            return;
          }
          if (data.job.status === "FAILED") {
            onEnded(data.job.error || "Course generation failed");
            return;
          }
          if (data.job.status === "CANCELLED") {
            onEnded("This course was cancelled");
            return;
          }
          setJob(data.job);
          if (data.job.status === "REVIEW") return; // checks go on after the approval
        } catch (err) {
          if (!active) return;
          if (axios.isAxiosError(err) && err.response?.status === 404) {
            onEnded("This generation request no longer exists");
            return;
          }
          // Anything else is likely temporary: keep polling
        }
        setPolls((count) => count + 1);
      },
      polls === 0 ? 0 : POLL_INTERVAL_MS
    );
    return () => {
      active = false;
      clearTimeout(timer);
    };
    // The callbacks change on every render and must not restart the timer
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [requestId, polls]);

  if (job?.status === "REVIEW") {
    return (
      <TopicReview
        job={job}
        onApproved={() => {
          setJob({ ...job, status: "PENDING" });
          setPolls((count) => count + 1);
        }}
        onCancelled={() => onEnded()}
      />
    );
  }

  const percent = job?.totalTopics
    ? Math.round((100 * (job.completedTopics ?? 0)) / job.totalTopics)
    : 0;

  return (
    <div className="max-w-2xl mx-auto">
      <Card title={job ? `Creating your ${job.subject} course` : "Creating your course"}>
        <p className="text-gray-600 mb-6">
          {job?.totalTopics
            ? `Finding the best video for each topic: ${job.completedTopics} of ${job.totalTopics} done.`
            : "Planning the topics..."}
        </p>
        {job?.waitingUntil && (
          <p className="mb-6 bg-yellow-50 border border-yellow-200 text-yellow-800 px-4 py-3 rounded">
            The video searches for today are used up. Your course continues by
            itself after {new Date(job.waitingUntil).toLocaleString()}; finished
            topics are kept.
          </p>
        )}
        <ProgressBar value={percent} label="Generation progress" />
        <p className="text-sm text-gray-500 mt-6">
          This can take several minutes. You can leave this page; the course will
          appear under My Courses when it's ready.
        </p>
      </Card>
    </div>
  );
};

// crypto.randomUUID is missing on plain http, and keys only need to be unique per user
const newRequestKey = () => `${Date.now()}-${Math.random().toString(36).slice(2)}`;

const GenerateForm: React.FC<{
  initialError: string;
  onStarted: (requestId: string) => void;
}> = ({ initialError, onStarted }) => {
  const [formData, setFormData] = useState({
    subject: "",
    difficulty: "beginner",
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(initialError);
  // Lets the server recognise a repeated request, e.g. when its first answer got lost
  const [requestKey, setRequestKey] = useState(newRequestKey);
  const [existing, setExisting] = useState<CourseSummary[]>([]);

  const difficultyOptions = [
    { value: "beginner", label: "Beginner", description: "New to the subject" },
    {
      value: "intermediate",
      label: "Intermediate",
      description: "Some experience",
    },
    {
      value: "advanced",
      label: "Advanced",
      description: "Experienced learner",
    },
  ];

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setError("");

    const found = await courseAPI
      .findExisting(formData.subject.trim(), formData.difficulty)
      .then(({ data }) => data.coursePaths)
      .catch(() => []); // only a suggestion, so carry on without it
    if (found.length) {
      setExisting(found);
      setLoading(false);
    } else {
      await generate();
    }
  };

  const generate = async () => {
    setLoading(true);
    setError("");
    try {
      const { data } = await courseAPI.generate(
        formData.subject.trim(),
        formData.difficulty,
        requestKey
      );
      onStarted(data.requestId);
    } catch (err) {
      setError(errorMessage(err, "Failed to start generating the course"));
      setLoading(false);
    }
  };

  const handleChange = (
    e: React.ChangeEvent<HTMLInputElement>
  ) => {
    setRequestKey(newRequestKey());
    setExisting([]);
    setFormData((prev) => ({
      ...prev,
      [e.target.name]: e.target.value,
    }));
  };

  return (
        <div className="max-w-4xl mx-auto">
          <div className="bg-white rounded-lg shadow-lg p-8">
            {/* Header */}
            <div className="text-center mb-8">
              <div className="flex items-center justify-center w-16 h-16 bg-blue-100 rounded-full mx-auto mb-4">
                <SparklesIcon className="h-8 w-8 text-blue-600" />
              </div>
              <h1 className="text-3xl font-bold text-gray-900 mb-2">
                Generate AI-Powered Course Path
              </h1>
              <p className="text-gray-600 max-w-2xl mx-auto">
                Create a personalized learning journey tailored to your skill
                level and interests. Our AI will generate a comprehensive course
                structure with topics, resources, and progress tracking.
              </p>
            </div>

            {error && (
              <div className="mb-6 bg-red-50 border border-red-200 text-red-700 px-4 py-3 rounded-lg">
                <div className="flex items-center">
                  <InformationCircleIcon className="h-5 w-5 mr-2" />
                  {error}
                </div>
              </div>
            )}

            <form onSubmit={handleSubmit} className="space-y-8">
              {/* Subject Input */}
              <div>
                <label
                  htmlFor="subject"
                  className="block text-lg font-semibold text-gray-900 mb-2"
                >
                  What would you like to learn?
                </label>
                <p className="text-gray-600 mb-4">
                  Enter a subject, skill, or topic you want to master. Be as
                  specific as possible for better results.
                </p>
                <input
                  id="subject"
                  name="subject"
                  type="text"
                  required
                  maxLength={200}
                  className="w-full px-4 py-3 border border-gray-300 rounded-lg text-lg focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-blue-500"
                  placeholder="e.g., React.js, Data Science, Digital Marketing, Python Programming..."
                  value={formData.subject}
                  onChange={handleChange}
                />
              </div>

              {/* Difficulty Selection */}
              <div>
                <label className="block text-lg font-semibold text-gray-900 mb-2">
                  What's your experience level?
                </label>
                <p className="text-gray-600 mb-4">
                  Choose your current knowledge level to get appropriately
                  structured content.
                </p>
                <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
                  {difficultyOptions.map((option) => (
                    <label
                      key={option.value}
                      className={`relative flex cursor-pointer rounded-lg border p-4 focus:outline-none ${
                        formData.difficulty === option.value
                          ? "border-blue-600 bg-blue-50"
                          : "border-gray-300 bg-white hover:bg-gray-50"
                      }`}
                    >
                      <input
                        type="radio"
                        name="difficulty"
                        value={option.value}
                        checked={formData.difficulty === option.value}
                        onChange={handleChange}
                        className="sr-only"
                      />
                      <div className="flex flex-col">
                        <div className="flex items-center">
                          <div className="text-sm">
                            <div
                              className={`font-semibold ${
                                formData.difficulty === option.value
                                  ? "text-blue-900"
                                  : "text-gray-900"
                              }`}
                            >
                              {option.label}
                            </div>
                            <div
                              className={`${
                                formData.difficulty === option.value
                                  ? "text-blue-700"
                                  : "text-gray-500"
                              }`}
                            >
                              {option.description}
                            </div>
                          </div>
                        </div>
                      </div>
                      {formData.difficulty === option.value && (
                        <div className="absolute -inset-px rounded-lg border-2 border-blue-600 pointer-events-none" />
                      )}
                    </label>
                  ))}
                </div>
              </div>

              {/* Features Info */}
              <div className="bg-blue-50 rounded-lg p-6">
                <h3 className="text-lg font-semibold text-blue-900 mb-3 flex items-center">
                  <AcademicCapIcon className="h-5 w-5 mr-2" />
                  What you'll get:
                </h3>
                <ul className="space-y-2 text-blue-800">
                  <li className="flex items-start">
                    <span className="w-1.5 h-1.5 bg-blue-600 rounded-full mt-2 mr-3 flex-shrink-0"></span>
                    Structured learning path with clear progression
                  </li>
                  <li className="flex items-start">
                    <span className="w-1.5 h-1.5 bg-blue-600 rounded-full mt-2 mr-3 flex-shrink-0"></span>
                    Curated topics and subtopics tailored to your level
                  </li>
                  <li className="flex items-start">
                    <span className="w-1.5 h-1.5 bg-blue-600 rounded-full mt-2 mr-3 flex-shrink-0"></span>
                    Progress tracking and completion status
                  </li>
                  <li className="flex items-start">
                    <span className="w-1.5 h-1.5 bg-blue-600 rounded-full mt-2 mr-3 flex-shrink-0"></span>
                    Recommended resources and learning materials
                  </li>
                </ul>
              </div>

              {/* Submit Button */}
              <div className="flex justify-end">
                <button
                  type="submit"
                  disabled={loading || existing.length > 0 || !formData.subject.trim()}
                  className="flex items-center px-8 py-3 bg-blue-600 text-white rounded-lg hover:bg-blue-700 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2 disabled:opacity-50 disabled:cursor-not-allowed transition-colors"
                >
                  {loading ? (
                    <>
                      <div className="animate-spin rounded-full h-5 w-5 border-b-2 border-white mr-2"></div>
                      Starting...
                    </>
                  ) : (
                    <>
                      <SparklesIcon className="h-5 w-5 mr-2" />
                      Generate Course Path
                    </>
                  )}
                </button>
              </div>
            </form>

            {existing.length > 0 && (
              <section aria-label="Existing courses" className="mt-8 border-t border-gray-200 pt-8">
                <h2 className="text-xl font-semibold text-gray-900 mb-2">
                  This course already exists
                </h2>
                <p className="text-gray-600 mb-6">
                  Start right away with one of these, or wait for a new one.
                </p>
                <CourseGrid courses={existing} />
                <button onClick={generate} disabled={loading} className="btn-secondary mt-6">
                  Generate a new one anyway
                </button>
              </section>
            )}
          </div>
        </div>
  );
};

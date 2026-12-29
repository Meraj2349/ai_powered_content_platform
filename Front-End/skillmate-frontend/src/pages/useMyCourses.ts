import { useEffect, useState } from "react";
import type { CourseSummary } from "../services/api";
import { courseAPI, errorMessage } from "../services/api";

export const useMyCourses = () => {
  const [created, setCreated] = useState<CourseSummary[]>([]);
  const [enrolled, setEnrolled] = useState<CourseSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    courseAPI
      .getMine()
      .then(({ data }) => {
        const newestFirst = (a: CourseSummary, b: CourseSummary) =>
          b.createdAt - a.createdAt;
        setCreated(data.userCoursePaths.createdCoursePaths.sort(newestFirst));
        setEnrolled(data.userCoursePaths.enrolledCoursePaths.sort(newestFirst));
      })
      .catch((err) => setError(errorMessage(err, "Failed to load courses")))
      .finally(() => setLoading(false));
  }, []);

  return { created, enrolled, loading, error };
};

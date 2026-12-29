import React, { useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { CourseGrid } from "../components/CourseCard";
import { Alert, Spinner } from "../components/ui";
import type { CourseSummary } from "../services/api";
import { courseAPI, errorMessage } from "../services/api";

export const ExplorePage: React.FC = () => {
  const [params, setParams] = useSearchParams();
  const query = params.get("q") ?? "";

  return (
    <>
      <h1 className="text-3xl font-bold text-gray-900 mb-6">Explore courses</h1>
      <form
        key={query}
        className="flex gap-3 mb-8"
        onSubmit={(e) => {
          e.preventDefault();
          const q = String(new FormData(e.currentTarget).get("q")).trim();
          setParams(q ? { q } : {});
        }}
      >
        <input
          name="q"
          type="search"
          aria-label="Search courses by title"
          placeholder="Search by title, e.g. Python"
          defaultValue={query}
          className="flex-1 min-w-0 px-4 py-2 border border-gray-300 rounded-lg bg-white focus:outline-none focus:ring-2 focus:ring-blue-500"
        />
        <button type="submit" className="btn-primary">
          Search
        </button>
      </form>
      {query && <Results key={query} query={query} />}
    </>
  );
};

const Results: React.FC<{ query: string }> = ({ query }) => {
  const [courses, setCourses] = useState<CourseSummary[] | null>(null);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    courseAPI
      .search(query)
      .then(({ data }) => active && setCourses(data.coursePaths))
      .catch((err) => active && setError(errorMessage(err, "Search failed")));
    return () => {
      active = false;
    };
  }, [query]);

  if (error) return <Alert>{error}</Alert>;
  if (!courses) return <Spinner />;
  if (!courses.length) {
    return <p className="text-gray-600">No courses match “{query}”.</p>;
  }
  return <CourseGrid courses={courses} />;
};

import React from "react";
import { Link } from "react-router-dom";
import { CourseGrid } from "../components/CourseCard";
import { Alert, Card, Spinner } from "../components/ui";
import type { CourseSummary } from "../services/api";
import { useMyCourses } from "./useMyCourses";

const Section: React.FC<{
  title: string;
  empty: string;
  courses: CourseSummary[];
}> = ({ title, empty, courses }) => (
  <section className="mb-10">
    <h2 className="text-2xl font-bold text-gray-900 mb-4">{title}</h2>
    {courses.length ? (
      <CourseGrid courses={courses} />
    ) : (
      <Card>
        <p className="text-gray-600">{empty}</p>
      </Card>
    )}
  </section>
);

export const CoursesPage: React.FC = () => {
  const { created, enrolled, loading, error } = useMyCourses();

  if (loading) return <Spinner />;

  return (
    <>
      <div className="flex items-center justify-between mb-8">
        <h1 className="text-3xl font-bold text-gray-900">My Courses</h1>
        <Link to="/generate" className="btn-primary">
          New course
        </Link>
      </div>
      <Alert>{error}</Alert>
      {!error && (
        <>
          <Section
            title="Learning"
            empty="You aren't enrolled in any courses yet."
            courses={enrolled}
          />
          <Section
            title="Created by me"
            empty="You haven't created any courses yet."
            courses={created}
          />
        </>
      )}
    </>
  );
};

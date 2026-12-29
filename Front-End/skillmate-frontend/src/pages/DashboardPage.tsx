import {
  AcademicCapIcon,
  CheckBadgeIcon,
  MagnifyingGlassIcon,
  PlusIcon,
} from "@heroicons/react/24/outline";
import React from "react";
import { Link } from "react-router-dom";
import { CourseGrid } from "../components/CourseCard";
import { Alert, Spinner } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import { useMyCourses } from "./useMyCourses";

const Stat: React.FC<{
  label: string;
  value: number;
  icon: typeof AcademicCapIcon;
}> = ({ label, value, icon: Icon }) => (
  <div className="bg-white p-6 rounded-lg shadow-md">
    <Icon className="h-8 w-8 text-blue-600 mb-4" />
    <h3 className="text-lg font-semibold text-gray-900">{label}</h3>
    <p className="text-3xl font-bold text-blue-600">{value}</p>
  </div>
);

export const DashboardPage: React.FC = () => {
  const { user } = useAuth();
  const { created, enrolled, loading, error } = useMyCourses();

  if (loading) return <Spinner />;

  const completed = enrolled.filter((course) => course.readiness === 100);
  const inProgress = enrolled.filter((course) => course.readiness !== 100);

  return (
    <>
      <h1 className="text-3xl font-bold text-gray-900">
        Welcome back, {user?.firstName}!
      </h1>
      <p className="mt-2 mb-8 text-gray-600">
        Continue your learning journey or create new course paths.
      </p>
      <Alert>{error}</Alert>

      <div className="mb-10 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6">
        <Link
          to="/generate"
          className="bg-white p-6 rounded-lg shadow-md hover:shadow-lg transition-shadow border-2 border-dashed border-blue-200 hover:border-blue-400"
        >
          <PlusIcon className="h-8 w-8 text-blue-600 mb-4" />
          <h3 className="text-lg font-semibold text-gray-900">
            Create a course path
          </h3>
          <p className="text-gray-600">Built by AI for your level</p>
        </Link>
        <Stat label="In progress" value={inProgress.length} icon={AcademicCapIcon} />
        <Stat label="Completed" value={completed.length} icon={CheckBadgeIcon} />
        <Stat label="Created" value={created.length} icon={PlusIcon} />
      </div>

      <div className="flex items-center justify-between mb-6">
        <h2 className="text-2xl font-bold text-gray-900">Continue learning</h2>
        <Link to="/courses" className="text-blue-600 hover:text-blue-700 font-medium">
          View all →
        </Link>
      </div>
      {inProgress.length ? (
        <CourseGrid courses={inProgress.slice(0, 3)} />
      ) : (
        <div className="bg-white rounded-lg shadow-md p-8 text-center">
          <MagnifyingGlassIcon className="h-12 w-12 text-gray-300 mx-auto mb-4" />
          <p className="text-gray-600 mb-6">
            Nothing in progress. Create a course or find one others have made.
          </p>
          <div className="flex justify-center gap-4">
            <Link to="/generate" className="btn-primary">
              Create a course
            </Link>
            <Link to="/explore" className="btn-secondary">
              Explore courses
            </Link>
          </div>
        </div>
      )}
    </>
  );
};

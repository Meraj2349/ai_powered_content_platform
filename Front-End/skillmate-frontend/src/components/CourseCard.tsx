import {
  AcademicCapIcon,
  BookOpenIcon,
  ClockIcon,
  LockClosedIcon,
  StarIcon,
} from "@heroicons/react/24/outline";
import React from "react";
import { Link } from "react-router-dom";
import type { CourseSummary } from "../services/api";
import { LevelBadge, ProgressBar } from "./ui";

export const CourseGrid: React.FC<{ courses: CourseSummary[] }> = ({
  courses,
}) => (
  <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
    {courses.map((course) => (
      <CourseCard key={course.id} course={course} />
    ))}
  </div>
);

const CourseCard: React.FC<{ course: CourseSummary }> = ({ course }) => (
  <article className="bg-white rounded-lg shadow-md p-6 hover:shadow-lg transition-shadow flex flex-col">
    <div className="flex items-start justify-between gap-2 mb-2">
      <div className="flex items-start space-x-2 min-w-0">
        <AcademicCapIcon className="h-6 w-6 text-blue-600 flex-shrink-0" />
        <h3 className="text-lg font-semibold text-gray-900 break-words min-w-0">
          {course.title}
        </h3>
      </div>
      <LevelBadge level={course.targetLevel} />
    </div>
    {course.description && (
      <p className="text-sm text-gray-600 mb-4">{course.description}</p>
    )}

    <div className="mt-auto space-y-3">
      {course.readiness !== undefined && (
        <ProgressBar value={course.readiness} label="Progress" />
      )}
      <div className="flex flex-wrap items-center gap-4 text-sm text-gray-600">
        <span className="flex items-center space-x-1">
          <BookOpenIcon className="h-4 w-4" />
          <span>
            {course.topicCount} {course.topicCount === 1 ? "topic" : "topics"}
          </span>
        </span>
        {course.published === false && (
          <span className="flex items-center space-x-1">
            <LockClosedIcon className="h-4 w-4" />
            <span>Private</span>
          </span>
        )}
        {!!course.reviewCount && !!course.averageRating && (
          <span className="flex items-center space-x-1">
            <StarIcon className="h-4 w-4 text-yellow-500" />
            <span>
              {course.averageRating.toFixed(1)} ({course.reviewCount})
            </span>
          </span>
        )}
        <span className="flex items-center space-x-1">
          <ClockIcon className="h-4 w-4" />
          <span>{new Date(course.createdAt).toLocaleDateString()}</span>
        </span>
      </div>
      <Link
        to={`/courses/${course.id}`}
        className="bg-blue-600 text-white py-2 px-4 rounded-md hover:bg-blue-700 transition-colors text-center block"
      >
        {course.readiness === undefined ? "View Course" : "Continue Learning"}
      </Link>
    </div>
  </article>
);

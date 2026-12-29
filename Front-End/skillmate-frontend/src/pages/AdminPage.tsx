import React, { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Alert, Card, Spinner } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import type { AdminUser, CourseSummary } from "../services/api";
import { adminAPI, errorMessage } from "../services/api";

export const AdminPage: React.FC = () => {
  const { user: me } = useAuth();
  const [users, setUsers] = useState<AdminUser[] | null>(null);
  const [courses, setCourses] = useState<CourseSummary[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    try {
      const [usersResponse, coursesResponse] = await Promise.all([
        adminAPI.getUsers(),
        adminAPI.getCourses(),
      ]);
      setUsers(usersResponse.data.users);
      setCourses(coursesResponse.data.coursePaths);
    } catch (err) {
      setError(errorMessage(err, "Failed to load admin data"));
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const run = async (question: string, action: () => Promise<unknown>) => {
    if (!window.confirm(question)) return;
    setBusy(true);
    setError("");
    try {
      await action();
      await load();
    } catch (err) {
      setError(errorMessage(err, "The action failed"));
    } finally {
      setBusy(false);
    }
  };

  if (!users) return error ? <Alert>{error}</Alert> : <Spinner />;

  return (
    <>
      <h1 className="text-3xl font-bold text-gray-900 mb-6">Admin</h1>
      <Alert>{error}</Alert>

      <Card title={`Users (${users.length})`}>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="text-gray-500 border-b border-gray-200">
              <tr>
                <th className="py-2 pr-4">Name</th>
                <th className="py-2 pr-4">Email</th>
                <th className="py-2 pr-4">Role</th>
                <th className="py-2">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {users.map((user) => (
                <tr key={user.id}>
                  <td className="py-3 pr-4">
                    {user.firstName} {user.lastName}
                  </td>
                  <td className="py-3 pr-4">{user.email}</td>
                  <td className="py-3 pr-4">{user.isAdmin ? "Admin" : "User"}</td>
                  <td className="py-3">
                    {user.id === me?.id ? (
                      <span className="text-gray-500">You</span>
                    ) : (
                      <div className="flex gap-2">
                        <button
                          className="btn-secondary"
                          disabled={busy}
                          onClick={() =>
                            run(
                              user.isAdmin
                                ? `Remove admin access from ${user.email}?`
                                : `Make ${user.email} an admin?`,
                              () => adminAPI.setAdmin(user.id, !user.isAdmin)
                            )
                          }
                        >
                          {user.isAdmin ? "Remove admin" : "Make admin"}
                        </button>
                        <button
                          className="btn-danger"
                          disabled={busy}
                          onClick={() =>
                            run(
                              `Delete ${user.email} and every course they created?`,
                              () => adminAPI.deleteUser(user.id)
                            )
                          }
                        >
                          Delete
                        </button>
                      </div>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>

      <Card title={`Courses (${courses.length})`}>
        <ul className="divide-y divide-gray-100">
          {courses.map((course) => (
            <li
              key={course.id}
              className="py-3 flex items-center justify-between gap-4"
            >
              <div className="min-w-0">
                <Link
                  to={`/courses/${course.id}`}
                  className="font-medium text-blue-600 break-words"
                >
                  {course.title}
                </Link>
                <p className="text-sm text-gray-500">
                  {course.createdBy} · {course.targetLevel} · {course.topicCount}{" "}
                  topics
                </p>
              </div>
              <button
                className="btn-danger"
                disabled={busy}
                onClick={() =>
                  run(`Delete "${course.title}" for everyone?`, () =>
                    adminAPI.deleteCourse(course.id)
                  )
                }
              >
                Delete
              </button>
            </li>
          ))}
        </ul>
      </Card>
    </>
  );
};

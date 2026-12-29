import type { InputHTMLAttributes, ReactNode } from "react";
import React from "react";

export const Spinner: React.FC = () => (
  <div className="flex items-center justify-center py-24" role="status">
    <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-blue-600" />
    <span className="sr-only">Loading</span>
  </div>
);

export const Alert: React.FC<{
  type?: "error" | "success";
  children: ReactNode;
}> = ({ type = "error", children }) =>
  children ? (
    <div
      role={type === "error" ? "alert" : "status"}
      className={`mb-6 border px-4 py-3 rounded ${
        type === "error"
          ? "bg-red-50 border-red-200 text-red-700"
          : "bg-green-50 border-green-200 text-green-800"
      }`}
    >
      {children}
    </div>
  ) : null;

export const Card: React.FC<{ title?: string; children: ReactNode }> = ({
  title,
  children,
}) => (
  <section className="bg-white rounded-lg shadow-md p-6 mb-6">
    {title && (
      <h2 className="text-xl font-semibold text-gray-900 mb-4">{title}</h2>
    )}
    {children}
  </section>
);

export const Field: React.FC<
  InputHTMLAttributes<HTMLInputElement> & { label: string; id: string }
> = ({ label, id, ...input }) => (
  <div>
    <label htmlFor={id} className="block text-sm font-medium text-gray-700">
      {label}
    </label>
    <input
      id={id}
      name={id}
      className="mt-1 block w-full px-3 py-2 border border-gray-300 placeholder-gray-500 text-gray-900 rounded-md bg-white focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-blue-500 disabled:bg-gray-100 sm:text-sm"
      {...input}
    />
  </div>
);

export const ProgressBar: React.FC<{ value: number; label: string }> = ({
  value,
  label,
}) => (
  <div>
    <div className="flex justify-between text-sm text-gray-600 mb-1">
      <span>{label}</span>
      <span>{value}%</span>
    </div>
    <div
      className="w-full bg-gray-200 rounded-full h-2"
      role="progressbar"
      aria-label={label}
      aria-valuenow={value}
      aria-valuemin={0}
      aria-valuemax={100}
    >
      <div
        className="bg-blue-600 h-2 rounded-full transition-all"
        style={{ width: `${value}%` }}
      />
    </div>
  </div>
);

export const LevelBadge: React.FC<{ level?: string }> = ({ level }) => {
  if (!level) return null;
  const colors: Record<string, string> = {
    beginner: "bg-green-100 text-green-800",
    intermediate: "bg-yellow-100 text-yellow-800",
    advanced: "bg-red-100 text-red-800",
  };
  return (
    <span
      className={`px-2 py-1 rounded-full text-xs font-medium capitalize ${
        colors[level.toLowerCase()] ?? "bg-gray-100 text-gray-800"
      }`}
    >
      {level}
    </span>
  );
};

export const AuthLayout: React.FC<{
  title: string;
  subtitle?: ReactNode;
  children: ReactNode;
}> = ({ title, subtitle, children }) => (
  <div className="min-h-screen flex items-center justify-center bg-gray-50 py-12 px-4 sm:px-6 lg:px-8">
    <div className="max-w-md w-full space-y-8">
      <div>
        <h1 className="mt-6 text-center text-3xl font-extrabold text-gray-900">
          {title}
        </h1>
        {subtitle && (
          <div className="mt-2 text-center text-sm text-gray-600">{subtitle}</div>
        )}
      </div>
      {children}
    </div>
  </div>
);

import axios, { AxiosError, type InternalAxiosRequestConfig } from "axios";

// Same origin by default; set VITE_API_BASE_URL when the API is hosted elsewhere
const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || "/api/v1";

export const storage = {
  get token() {
    return localStorage.getItem("token");
  },
  setSession(jwt: string, refreshToken: string) {
    localStorage.setItem("token", jwt);
    localStorage.setItem("refreshToken", refreshToken);
  },
  clear() {
    ["token", "refreshToken", "user", "generationRequest"].forEach((key) =>
      localStorage.removeItem(key)
    );
  },
};

const api = axios.create({ baseURL: API_BASE_URL });

api.interceptors.request.use((config) => {
  if (storage.token) {
    config.headers.Authorization = `Bearer ${storage.token}`;
  }
  return config;
});

let pendingRefresh: Promise<string> | null = null;

// Concurrent 401s share one refresh call
const refreshAccessToken = () => {
  pendingRefresh ??= axios
    .get(`${API_BASE_URL}/auth/refresh`, {
      params: { refreshToken: localStorage.getItem("refreshToken") },
    })
    .then((response) => {
      localStorage.setItem("token", response.data.jwt);
      return response.data.jwt as string;
    })
    .finally(() => {
      pendingRefresh = null;
    });
  return pendingRefresh;
};

// On these, a 401 means wrong credentials rather than an expired session
const isCredentialRequest = (url = "") =>
  /^\/auth\/(login|signup|forget-password)/.test(url);

const endSession = () => {
  storage.clear();
  window.location.assign("/login");
};

api.interceptors.response.use(undefined, async (error: AxiosError) => {
  const request = error.config as
    | (InternalAxiosRequestConfig & { retried?: boolean })
    | undefined;
  if (
    error.response?.status !== 401 ||
    !request ||
    isCredentialRequest(request.url)
  ) {
    throw error;
  }
  if (request.retried || !localStorage.getItem("refreshToken")) {
    endSession();
    throw error;
  }
  try {
    await refreshAccessToken();
  } catch (refreshError) {
    // Stay signed in if the server was merely unreachable or busy
    if (axios.isAxiosError(refreshError) && refreshError.response?.status === 401) {
      endSession();
    }
    throw error;
  }
  request.retried = true;
  return api(request);
});

export const errorMessage = (error: unknown, fallback: string): string => {
  if (axios.isAxiosError(error)) {
    if (!error.response) return "Cannot reach the server. Please try again.";
    return error.response.data?.message || fallback;
  }
  return fallback;
};

export interface User {
  id: string;
  email: string;
  firstName: string;
  lastName?: string;
  isVerified: boolean;
  roles: string[];
}

export interface AuthResponse {
  success: boolean;
  message: string;
  userInfo: User;
  jwt: string;
  refreshToken: string;
}

export interface CourseSummary {
  id: string;
  title: string;
  description?: string;
  targetLevel?: string;
  createdAt: number;
  createdBy?: string;
  /** False if only its creator can see it. */
  published?: boolean;
  topicCount: number;
  averageRating?: number | null;
  reviewCount?: number;
  readiness?: number;
}

export interface Topic {
  id: string;
  name: string;
  description?: string;
  estimatedTimeMin?: number | null;
  tags?: string[];
  videoInfo?: {
    youtubeUrl?: string;
    title?: string;
    startTime?: number;
    endTime?: number;
  } | null;
  /** Why the main video was chosen; missing in older courses. */
  videoReason?: string | null;
  /** The video to play for this learner; null if none works any more. */
  videoId: string | null;
  /** The videos the learner can choose from. */
  videoIds: string[];
  /** A video is being looked for, which can take a day or more. */
  searching?: boolean;
}

export interface Review {
  reviewerId: string;
  reviewerName: string;
  rating: number;
  comment?: string;
  reviewDate: number;
}

export interface Course {
  id: string;
  creatorId?: string;
  title: string;
  description?: string;
  targetLevel?: string;
  createdAt: number;
  createdBy?: string;
  revision?: number;
  /** Set if this is a copy of someone's course. */
  originalAuthor?: string | null;
  /** False if only its creator can see it. */
  published?: boolean | null;
  reviews?: Review[] | null;
  averageRating?: number | null;
}

/** What the current user can do with a course. It can be edited until somebody else learns with it. */
export interface CourseAccess {
  owner: boolean;
  editable: boolean;
  maxTopics: number;
}

/** A course's title and complete list of topics. Topics without an ID are new. */
export interface Outline {
  title: string;
  /** The course's revision the changes are based on. */
  revision: number;
  topics: { id?: string; name: string; videoUrl?: string }[];
}

export interface Progress {
  id: string;
  readiness: number;
  progress: { topicId: string; covered: boolean }[];
}

export interface GenerationJob {
  id: string;
  subject: string;
  difficulty: string;
  /** REVIEW: the topics are planned and wait for the learner's approval. */
  status: "PENDING" | "RUNNING" | "REVIEW" | "COMPLETED" | "FAILED" | "CANCELLED";
  topics?: string[];
  maxTopics?: number;
  completedTopics?: number;
  totalTopics?: number;
  /** Topics no suitable video was found for. */
  skippedTopics?: string[];
  /** Set while the job waits for the next day's video searches. */
  waitingUntil?: number | null;
  coursePathId?: string;
  error?: string;
}

export interface AdminUser {
  id: string;
  email: string;
  firstName: string;
  lastName?: string;
  isAdmin: boolean;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface SignupRequest extends LoginRequest {
  firstName: string;
  lastName?: string;
}

export const authAPI = {
  login: (data: LoginRequest) => api.post<AuthResponse>("/auth/login", data),
  signup: (data: SignupRequest) => api.post<AuthResponse>("/auth/signup", data),
  sendVerificationCode: () => api.post("/auth/email-verification/code"),
  verifyEmail: (verificationCode: string) =>
    api.post("/auth/email-verification/verify", { verificationCode }),
  sendResetCode: (email: string) =>
    api.post("/auth/forget-password/code", { email }),
  resetPassword: (data: {
    email: string;
    verificationCode: string;
    newPassword: string;
  }) => api.post<AuthResponse>("/auth/forget-password/verify-and-reset", data),
};

export const userAPI = {
  getInfo: () => api.get<{ userInfo: User }>("/user/info"),
  updateName: (newFirstName: string, newLastName: string) =>
    api.patch("/user/update/name", { newFirstName, newLastName }),
  updatePassword: (oldPassword: string, newPassword: string) =>
    api.patch("/user/update/password", { oldPassword, newPassword }),
  deleteAccount: () => api.delete("/user/delete"),
};

const COURSE = "/content/course-path";

/** Lets the server recognise a repeated request, e.g. when its first answer got lost. */
// crypto.randomUUID is missing on plain http, and keys only need to be unique per user
export const newRequestKey = () => `${Date.now()}-${Math.random().toString(36).slice(2)}`;

export const courseAPI = {
  generate: (subject: string, difficulty: string, requestKey: string) =>
    api.post<{ requestId: string }>(
      `${COURSE}/generate`,
      { subject, difficulty },
      { headers: { "Idempotency-Key": requestKey } }
    ),
  getGenerationStatus: (requestId: string) =>
    api.get<{ job: GenerationJob }>(`${COURSE}/generate/status/${requestId}`),
  /** The learner's unfinished course, for instance one started on another device. */
  getCurrentGeneration: () =>
    api.get<{ job: GenerationJob | null }>(`${COURSE}/generate/current`),
  approveTopics: (requestId: string, topics: string[]) =>
    api.put(`${COURSE}/generate/${requestId}/topics`, { topics }),
  cancelGeneration: (requestId: string) =>
    api.delete(`${COURSE}/generate/${requestId}`),
  getMine: () =>
    api.get<{
      userCoursePaths: {
        createdCoursePaths: CourseSummary[];
        enrolledCoursePaths: CourseSummary[];
      };
    }>(`${COURSE}/mine`),
  search: (query: string) =>
    api.get<{ coursePaths: CourseSummary[] }>(`${COURSE}/search`, {
      params: { query },
    }),
  /** Courses that already exist for exactly this subject and level. */
  findExisting: (subject: string, difficulty: string) =>
    api.get<{ coursePaths: CourseSummary[] }>(`${COURSE}/similar`, {
      params: { subject, difficulty },
    }),
  getById: (id: string) =>
    api.get<{ coursePath: Course; topics: Topic[]; access: CourseAccess }>(`${COURSE}/${id}`),
  /** Creates a private copy that belongs to the learner. */
  copy: (id: string, requestKey: string) =>
    api.post<{ coursePathId: string }>(`${COURSE}/${id}/copy`, null, {
      headers: { "Idempotency-Key": requestKey },
    }),
  saveOutline: (id: string, outline: Outline) =>
    api.put(`${COURSE}/${id}/outline`, outline),
  setPublished: (id: string, published: boolean) =>
    api.put(`${COURSE}/${id}/published`, { published }),
  enroll: (coursePathId: string) =>
    api.post(`${COURSE}/enroll`, { coursePathId }),
  addReview: (coursePathId: string, rating: number, comment: string) =>
    api.post(`${COURSE}/review`, { coursePathId, rating, comment }),
  getProgress: (coursePathId: string) =>
    api.get<{ progress: Progress }>(`${COURSE}/progress/${coursePathId}`),
  chooseVideo: (progressId: string, topicId: string, videoId: string) =>
    api.put(`${COURSE}/progress/${progressId}/topics/${topicId}/video`, { videoId }),
  toggleTopic: (progressId: string, topicId: string) =>
    api.post<{ data: { isCovered: boolean; newReadiness: number } }>(
      `${COURSE}/progress/toggle-topic-status`,
      { progressId, topicId }
    ),
};

export const adminAPI = {
  getUsers: () => api.get<{ users: AdminUser[] }>("/admin/users"),
  getCourses: () =>
    api.get<{ coursePaths: CourseSummary[] }>("/admin/course-paths"),
  deleteUser: (userId: string) =>
    api.delete("/admin/user/delete", { data: { userId } }),
  deleteCourse: (coursePathId: string) =>
    api.delete("/admin/course-path/delete", { data: { coursePathId } }),
  setAdmin: (userId: string, admin: boolean) =>
    api.post("/admin/users/manage-admin-privilege", {
      userId,
      action: admin ? "GRANT" : "REVOKE",
    }),
};

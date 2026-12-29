import { act, fireEvent, render, screen } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import type { GenerationJob } from "../../services/api";
import { server } from "../../test/server";
import { GenerateCoursePage } from "./GenerateCoursePage";

const STATUS = "*/api/v1/content/course-path/generate/status/r1";
const SIMILAR = "*/api/v1/content/course-path/similar";
const GENERATE = "*/api/v1/content/course-path/generate";
const CURRENT = `${GENERATE}/current`;

const job = (fields: Partial<GenerationJob>) =>
  HttpResponse.json({
    job: { id: "r1", subject: "Python", difficulty: "beginner", status: "RUNNING", ...fields },
  });

/** Answers status checks one by one, repeating the last answer. */
const statusReplies = (...replies: (() => Response)[]) =>
  server.use(
    http.get(STATUS, () => (replies.length > 1 ? replies.shift()! : replies[0])() as HttpResponse<never>)
  );

const CourseStub = () => {
  const skipped: string[] = useLocation().state?.skippedTopics ?? [];
  return <p>Course page{skipped.length > 0 && ` without ${skipped.join(", ")}`}</p>;
};

const show = () =>
  render(
    <MemoryRouter initialEntries={["/generate"]}>
      <Routes>
        <Route path="/generate" element={<GenerateCoursePage />} />
        <Route path="/courses/:id" element={<CourseStub />} />
      </Routes>
    </MemoryRouter>
  );

const realSetTimeout = setTimeout;

/** Lets time pass, and replies arrive, until the text appears. */
const eventually = async (text: string | RegExp) => {
  for (let second = 0; second < 30 && !screen.queryByText(text); second++) {
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1000);
      await new Promise((resolve) => realSetTimeout(resolve));
    });
  }
  expect(screen.getByText(text)).toBeInTheDocument();
};

/** Opens the page and waits for the form. */
const open = async () => {
  show();
  await eventually("What would you like to learn?");
};

// fireEvent, because user-event waits on timers that are faked here
const submit = () => {
  fireEvent.change(screen.getByPlaceholderText(/Python Programming/), { target: { value: " Python " } });
  fireEvent.click(screen.getByRole("button", { name: /generate/i }));
};

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
  server.use(http.get(SIMILAR, () => HttpResponse.json({ coursePaths: [] })));
  server.use(http.get(CURRENT, () => HttpResponse.json({ job: null })));
});

it("starts a course, shows progress and opens the finished course", async () => {
  server.use(
    http.post(GENERATE, async ({ request }) => {
      expect(await request.json()).toMatchObject({ subject: "Python", difficulty: "beginner" });
      return HttpResponse.json({ requestId: "r1" }, { status: 202 });
    })
  );
  statusReplies(
    () => job({ status: "PENDING" }),
    () => job({ completedTopics: 3, totalTopics: 15 }),
    () => job({ status: "COMPLETED", coursePathId: "c1" })
  );
  await open();
  submit();
  await eventually("Planning the topics...");
  await eventually(/3 of 15 done/);
  await eventually("Course page");
  expect(localStorage.getItem("generationRequest")).toBeNull();
});

it("continues a running course after a reload", async () => {
  localStorage.setItem("generationRequest", "r1");
  statusReplies(() => job({ completedTopics: 7, totalTopics: 15 }));
  show();
  await eventually(/7 of 15 done/);
});

it("returns to the form with the reason when generation fails", async () => {
  localStorage.setItem("generationRequest", "r1");
  statusReplies(() => job({ status: "FAILED", error: "Please try again later." }));
  show();
  await eventually("Please try again later.");
  expect(screen.getByRole("button", { name: /generate/i })).toBeInTheDocument();
  expect(localStorage.getItem("generationRequest")).toBeNull();
});

it("keeps checking through a temporary server error", async () => {
  localStorage.setItem("generationRequest", "r1");
  statusReplies(
    () => new HttpResponse(null, { status: 503 }),
    () => job({ completedTopics: 1, totalTopics: 15 })
  );
  show();
  await eventually(/1 of 15 done/);
});

it("shows why a course could not be started", async () => {
  server.use(
    http.post(GENERATE, () => HttpResponse.json({ message: "Please verify your email" }, { status: 403 }))
  );
  await open();
  submit();
  await eventually("Please verify your email");
});

it("explains the wait when the daily video searches are used up", async () => {
  localStorage.setItem("generationRequest", "r1");
  const waitingUntil = new Date("2026-01-02T08:01:00Z").getTime();
  statusReplies(() => job({ status: "PENDING", completedTopics: 4, totalTopics: 15, waitingUntil }));
  show();
  await eventually(/video searches for today are used up/i);
  expect(screen.getByText(/4 of 15/)).toBeInTheDocument();
  expect(screen.getByText(new RegExp(new Date(waitingUntil).toLocaleString().slice(0, 8)))).toBeInTheDocument();
});

it("passes topics without a video on to the course page", async () => {
  localStorage.setItem("generationRequest", "r1");
  statusReplies(() => job({ status: "COMPLETED", coursePathId: "c1", skippedTopics: ["Rare topic"] }));
  show();
  await eventually("Course page without Rare topic");
});

it("repeats an unanswered request with the same key, and uses a new key for a new subject", async () => {
  const keys: (string | null)[] = [];
  server.use(
    http.post(GENERATE, ({ request }) => {
      keys.push(request.headers.get("Idempotency-Key"));
      return HttpResponse.error();
    })
  );
  await open();
  for (let attempt = 0; attempt < 2; attempt++) {
    submit();
    await eventually(/Cannot reach the server/);
  }
  fireEvent.change(screen.getByPlaceholderText(/Python Programming/), { target: { value: "Java" } });
  fireEvent.click(screen.getByRole("button", { name: /generate/i }));
  await eventually(/Cannot reach the server/);
  expect(keys[0]).toBeTruthy();
  expect(keys[1]).toBe(keys[0]);
  expect(keys[2]).not.toBe(keys[0]);
});

const existing = { id: "c9", title: "Python Learning Path", targetLevel: "beginner", topicCount: 12, createdAt: 0 };

/** Counts the courses that are started. */
const countStarts = () => {
  const starts: string[] = [];
  server.use(
    http.post(GENERATE, () => {
      starts.push("r1");
      return HttpResponse.json({ requestId: "r1" }, { status: 202 });
    })
  );
  statusReplies(() => job({ status: "PENDING" }));
  return starts;
};

it("offers an existing course before generating another one", async () => {
  const starts = countStarts();
  server.use(
    http.get(SIMILAR, ({ request }) => {
      const params = new URL(request.url).searchParams;
      expect(params.get("subject")).toBe("Python");
      expect(params.get("difficulty")).toBe("beginner");
      return HttpResponse.json({ coursePaths: [existing] });
    })
  );
  await open();
  submit();
  await eventually("Python Learning Path");
  expect(screen.getByRole("link", { name: /view course/i })).toHaveAttribute("href", "/courses/c9");
  expect(starts).toHaveLength(0);
});

it("generates a new course anyway when asked, once", async () => {
  const starts = countStarts();
  server.use(http.get(SIMILAR, () => HttpResponse.json({ coursePaths: [existing] })));
  await open();
  submit();
  await eventually("Python Learning Path");
  const anyway = screen.getByRole("button", { name: /generate a new one anyway/i });
  fireEvent.click(anyway);
  fireEvent.click(anyway);
  await eventually("Planning the topics...");
  expect(starts).toHaveLength(1);
});

it("forgets the offer when the subject changes", async () => {
  server.use(http.get(SIMILAR, () => HttpResponse.json({ coursePaths: [existing] })));
  await open();
  submit();
  await eventually("Python Learning Path");
  fireEvent.change(screen.getByPlaceholderText(/Python Programming/), { target: { value: "Java" } });
  expect(screen.queryByText("Python Learning Path")).not.toBeInTheDocument();
});

it("still generates when looking for existing courses fails", async () => {
  const starts = countStarts();
  server.use(http.get(SIMILAR, () => new HttpResponse(null, { status: 500 })));
  await open();
  submit();
  await eventually("Planning the topics...");
  expect(starts).toHaveLength(1);
});

const topics = ["Variables", "Loops", "Files"];
const review = () => job({ status: "REVIEW", topics, maxTopics: 4, totalTopics: 3 });
const TOPICS = `${GENERATE}/r1/topics`;
const topicNames = () =>
  screen.getAllByRole<HTMLInputElement>("textbox", { name: /^Topic \d/ }).map((input) => input.value);
const click = (name: string | RegExp) => fireEvent.click(screen.getByRole("button", { name }));

const showReview = async () => {
  localStorage.setItem("generationRequest", "r1");
  statusReplies(review);
  show();
  await eventually("Review the topics");
};

it("lets the learner change the topics before videos are searched", async () => {
  let approved: unknown;
  await showReview();
  expect(topicNames()).toEqual(topics);

  click("Move Files up");
  click("Remove Variables");
  click("Add a topic");
  fireEvent.change(screen.getByRole("textbox", { name: "Topic 3" }), { target: { value: "Classes" } });
  expect(topicNames()).toEqual(["Files", "Loops", "Classes"]);

  server.use(
    http.put(TOPICS, async ({ request }) => {
      approved = await request.json();
      return HttpResponse.json({ success: true });
    })
  );
  statusReplies(() => job({ completedTopics: 1, totalTopics: 3 }));
  click("Find videos");
  await eventually(/1 of 3 done/);
  expect(approved).toEqual({ topics: ["Files", "Loops", "Classes"] });
});

it("keeps the learner's changes while the review is open", async () => {
  await showReview();
  click("Remove Loops");
  await act(async () => {
    await vi.advanceTimersByTimeAsync(20_000);
  });
  expect(topicNames()).toEqual(["Variables", "Files"]);
});

it("keeps the changes and explains when the topics are refused", async () => {
  await showReview();
  server.use(http.put(TOPICS, () => HttpResponse.json({ message: "\"Loops\" is in the list twice" }, { status: 400 })));
  fireEvent.change(screen.getByRole("textbox", { name: "Topic 1" }), { target: { value: "loops" } });
  click("Find videos");
  await eventually(/is in the list twice/);
  expect(topicNames()).toEqual(["loops", "Loops", "Files"]);
});

it("limits the number of topics and keeps at least one", async () => {
  await showReview();
  click("Add a topic");
  expect(screen.getByRole("button", { name: "Add a topic" })).toBeDisabled();
  click("Remove Variables");
  click("Remove Loops");
  click("Remove Files");
  expect(screen.getByRole("button", { name: /^Remove/ })).toBeDisabled();
});

it("starts over when the learner doesn't want the plan", async () => {
  let cancelled = false;
  await showReview();
  server.use(
    http.delete(`${GENERATE}/r1`, () => {
      cancelled = true;
      return HttpResponse.json({ success: true });
    })
  );
  click("Start over");
  await eventually("What would you like to learn?");
  expect(cancelled).toBe(true);
  expect(localStorage.getItem("generationRequest")).toBeNull();
});

it("continues a course that was started on another device", async () => {
  server.use(http.get(CURRENT, () => review()));
  statusReplies(review);
  show();
  await eventually("Review the topics");
});

it("shows the form when looking for a running course fails", async () => {
  server.use(http.get(CURRENT, () => new HttpResponse(null, { status: 500 })));
  await open();
});

it("returns to the form when the plan was cancelled elsewhere", async () => {
  localStorage.setItem("generationRequest", "r1");
  statusReplies(() => job({ status: "CANCELLED" }));
  show();
  await eventually(/was cancelled/);
});

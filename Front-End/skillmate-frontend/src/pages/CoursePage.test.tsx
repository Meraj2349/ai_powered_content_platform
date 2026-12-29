import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { MemoryRouter, Route, Routes, useParams } from "react-router-dom";
import { expect, it } from "vitest";
import { AuthProvider } from "../contexts/AuthContext";
import type { Course, CourseAccess, Topic } from "../services/api";
import { server } from "../test/server";
import { CoursePage } from "./CoursePage";

const COURSE = "*/api/v1/content/course-path";
const [A, B] = ["aaaaaaaaaaa", "bbbbbbbbbbb"];

const loops: Topic = {
  id: "t1",
  name: "Loops",
  videoInfo: { youtubeUrl: `https://www.youtube.com/watch?v=${A}`, startTime: 30 },
  videoId: A,
  videoIds: [A, B],
};

const EditStub = () => <p>Editing {useParams().id}</p>;

const publicAccess: CourseAccess = { owner: false, editable: false, maxTopics: 15 };

const open = async (topic: Topic, enrolled = true, course: Partial<Course> = {}, access = publicAccess) => {
  server.use(
    http.get(`${COURSE}/c1`, () =>
      HttpResponse.json({ coursePath: { id: "c1", title: "Python", createdAt: 0, ...course }, topics: [topic], access })
    ),
    http.get(`${COURSE}/progress/c1`, () =>
      enrolled
        ? HttpResponse.json({ progress: { id: "p1", readiness: 0, progress: [{ topicId: "t1", covered: false }] } })
        : new HttpResponse(null, { status: 404 })
    )
  );
  render(
    <MemoryRouter initialEntries={["/courses/c1"]}>
      <AuthProvider>
        <Routes>
          <Route path="/courses/:id" element={<CoursePage />} />
          <Route path="/courses/:id/edit" element={<EditStub />} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>
  );
  await screen.findByRole("heading", { name: "Loops" });
};

const another = () => screen.queryByRole("button", { name: /try another video/i });
const playing = () => screen.getByTitle("Loops").getAttribute("src");

it("switches to the next video and back around", async () => {
  const chosen: unknown[] = [];
  server.use(
    http.put(`${COURSE}/progress/p1/topics/t1/video`, async ({ request }) => {
      chosen.push(await request.json());
      return HttpResponse.json({});
    })
  );
  await open(loops);
  expect(playing()).toContain(`${A}?start=30`);
  await userEvent.click(another()!);
  // The start time belongs to the original video only
  await expect.poll(playing).toMatch(new RegExp(`${B}\\??$`));
  await userEvent.click(another()!);
  await expect.poll(playing).toContain(`${A}?start=30`);
  expect(chosen).toEqual([{ videoId: B }, { videoId: A }]);
});

it("keeps the current video when switching fails", async () => {
  server.use(
    http.put(`${COURSE}/progress/p1/topics/t1/video`, () =>
      HttpResponse.json({ message: "This video is gone" }, { status: 400 })
    )
  );
  await open(loops);
  await userEvent.click(another()!);
  expect(await screen.findByText("This video is gone")).toBeInTheDocument();
  expect(playing()).toContain(A);
});

it("offers no switch without an alternative", async () => {
  await open({ ...loops, videoIds: [A] });
  expect(another()).toBeNull();
});

it("offers no switch before enrolling", async () => {
  await open(loops, false);
  expect(another()).toBeNull();
});

it("says so when no video works any more", async () => {
  await open({ ...loops, videoId: null, videoIds: [] });
  expect(screen.getByText(/no video is available/i)).toBeInTheDocument();
});

it("shows why a video was chosen only while that video is shown", async () => {
  server.use(http.put(`${COURSE}/progress/p1/topics/t1/video`, () => HttpResponse.json({})));
  await open({ ...loops, videoReason: "Short and clear" });
  expect(screen.getByText("Why this video:")).toBeInTheDocument();
  expect(screen.getByText(/Short and clear/)).toBeInTheDocument();
  await userEvent.click(another()!);
  await expect.poll(() => screen.queryByText(/Short and clear/)).toBeNull();
});

it("shows older courses as before", async () => {
  await open({ ...loops, description: "Learn about Loops - Short and clear" });
  expect(screen.getByText("Learn about Loops - Short and clear")).toBeInTheDocument();
  expect(screen.queryByText("Why this video:")).toBeNull();
});

it("copies a course in order to edit it, once per click", async () => {
  const keys: (string | null)[] = [];
  server.use(
    http.post(`${COURSE}/c1/copy`, ({ request }) => {
      keys.push(request.headers.get("Idempotency-Key"));
      return keys.length === 1 ? HttpResponse.error() : HttpResponse.json({ coursePathId: "c2" });
    })
  );
  await open(loops);
  expect(screen.queryByRole("link", { name: "Edit course" })).toBeNull();
  const copy = screen.getByRole("button", { name: "Copy and edit" });
  await userEvent.click(copy);
  expect(await screen.findByText(/Cannot reach the server/)).toBeInTheDocument();
  await userEvent.click(copy);
  expect(await screen.findByText("Editing c2")).toBeInTheDocument();
  expect(keys[0]).toBeTruthy();
  expect(keys[1]).toBe(keys[0]);
});

it("lets the owner edit and publish a private course", async () => {
  const sent: unknown[] = [];
  server.use(
    http.put(`${COURSE}/c1/published`, async ({ request }) => {
      sent.push(await request.json());
      return HttpResponse.json({});
    })
  );
  await open(loops, true, { published: false, originalAuthor: "Grace" }, { owner: true, editable: true, maxTopics: 15 });
  expect(screen.getByRole("link", { name: "Edit course" })).toHaveAttribute("href", "/courses/c1/edit");
  expect(screen.getByText(/Only you can see this course/)).toBeInTheDocument();
  expect(screen.getByText(/Based on a course by Grace/)).toBeInTheDocument();
  await userEvent.click(screen.getByRole("button", { name: "Publish" }));
  await userEvent.click(await screen.findByRole("button", { name: "Make private" }));
  expect(await screen.findByRole("button", { name: "Publish" })).toBeInTheDocument();
  expect(sent).toEqual([{ published: true }, { published: false }]);
});

it("offers the owner a copy once others learn with the course", async () => {
  await open(loops, true, {}, { owner: true, editable: false, maxTopics: 15 });
  expect(screen.getByRole("button", { name: "Copy and edit" })).toBeInTheDocument();
  expect(screen.queryByRole("link", { name: "Edit course" })).toBeNull();
  expect(screen.queryByRole("button", { name: "Make private" })).toBeNull();
});

it("says so while a video is being looked for", async () => {
  await open({ ...loops, videoId: null, videoIds: [], searching: true });
  expect(screen.getByText(/looking for a video/i)).toBeInTheDocument();
});

import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { expect, it } from "vitest";
import type { CourseAccess } from "../services/api";
import { server } from "../test/server";
import { EditCoursePage } from "./EditCoursePage";

const COURSE = "*/api/v1/content/course-path/c1";

const open = (access: Partial<CourseAccess> = {}) => {
  server.use(
    http.get(COURSE, () =>
      HttpResponse.json({
        coursePath: { id: "c1", title: "Python", createdAt: 0, revision: 3 },
        topics: [
          { id: "t1", name: "Loops", videoId: null, videoIds: [] },
          { id: "t2", name: "Lists", videoId: null, videoIds: [] },
        ],
        access: { owner: true, editable: true, maxTopics: 3, ...access },
      })
    )
  );
  render(
    <MemoryRouter initialEntries={["/courses/c1/edit"]}>
      <Routes>
        <Route path="/courses/:id" element={<p>Course page</p>} />
        <Route path="/courses/:id/edit" element={<EditCoursePage />} />
      </Routes>
    </MemoryRouter>
  );
};

const click = (name: string) => userEvent.click(screen.getByRole("button", { name }));

it("saves the title, the kept topics and a new one with its video", async () => {
  let sent: unknown;
  server.use(
    http.put(`${COURSE}/outline`, async ({ request }) => {
      sent = await request.json();
      return HttpResponse.json({});
    })
  );
  open();
  await userEvent.type(await screen.findByLabelText("Title"), " basics");
  await click("Move Lists up");
  await click("Add a topic");
  expect(screen.getByLabelText("Topic 3")).toHaveFocus();
  await userEvent.type(screen.getByLabelText("Topic 3"), "Files");
  await userEvent.type(screen.getByLabelText("YouTube link for topic 3 (optional)"), "https://youtu.be/bbbbbbbbbbb");
  expect(screen.queryByLabelText("YouTube link for topic 1 (optional)")).toBeNull(); // it has its videos already
  expect(screen.getByRole("button", { name: "Add a topic" })).toBeDisabled();
  await click("Save changes");
  expect(await screen.findByText("Course page")).toBeInTheDocument();
  expect(sent).toEqual({
    title: "Python basics",
    revision: 3,
    topics: [
      { id: "t2", name: "Lists" },
      { id: "t1", name: "Loops" },
      { name: "Files", videoUrl: "https://youtu.be/bbbbbbbbbbb" },
    ],
  });
});

it("keeps the changes and explains when they can't be saved", async () => {
  server.use(
    http.put(`${COURSE}/outline`, () =>
      HttpResponse.json({ message: "This course was changed meanwhile. Please reload the page." }, { status: 409 })
    )
  );
  open();
  await screen.findByLabelText("Title");
  await click("Remove Loops");
  await click("Save changes");
  expect(await screen.findByText(/changed meanwhile/)).toBeInTheDocument();
  expect(screen.getByLabelText("Topic 1")).toHaveValue("Lists");
  expect(screen.queryByLabelText("Topic 2")).toBeNull();
});

it("goes back to the course if it can't be edited", async () => {
  open({ editable: false });
  expect(await screen.findByText("Course page")).toBeInTheDocument();
});

it("says so when the course can't be loaded", async () => {
  server.use(http.get(COURSE, () => HttpResponse.json({ message: "Course path not found" }, { status: 404 })));
  render(
    <MemoryRouter initialEntries={["/courses/c1/edit"]}>
      <Routes>
        <Route path="/courses/:id/edit" element={<EditCoursePage />} />
      </Routes>
    </MemoryRouter>
  );
  expect(await screen.findByText("Course path not found")).toBeInTheDocument();
});

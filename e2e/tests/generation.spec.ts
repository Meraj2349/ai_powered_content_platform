import { expect, type Page, test } from "@playwright/test";
import { execSync } from "node:child_process";

const MAIL_URL = process.env.MAIL_URL ?? "http://localhost:8025";
const COMPOSE = "docker compose -f ../docker-compose.yml -f compose.yml";
const KILL_WORKER = process.env.KILL_WORKER ?? `${COMPOSE} kill analyzer`;
const START_WORKER = process.env.START_WORKER ?? `${COMPOSE} up -d analyzer`;

const verificationCode = async (page: Page, email: string) => {
  let code: string | undefined;
  await expect(async () => {
    const found = await (await page.request.get(`${MAIL_URL}/api/v1/search?query=to:${email}`)).json();
    const mail = await (await page.request.get(`${MAIL_URL}/api/v1/message/${found.messages[0].ID}`)).json();
    code = mail.HTML.match(/class="verification-code">([^<]+)</)[1];
  }).toPass({ timeout: 20_000 });
  return code!.trim();
};

const signUp = async (page: Page) => {
  const email = `learner-${Date.now()}@example.com`;
  await page.goto("/signup");
  await page.getByLabel("First name").fill("Ada");
  await page.getByLabel("Email address").fill(email);
  await page.getByLabel(/^Password/).fill("password123");
  await page.getByLabel("Confirm password").fill("password123");
  await page.locator("form button[type=submit]").click();
  await page.waitForURL((url) => url.pathname !== "/signup");
  await page.goto("/verify-email");
  await page.getByRole("button", { name: "Email me a code" }).click();
  await page.getByLabel("Verification code").fill(await verificationCode(page, email));
  await page.locator("form button[type=submit]").click();
  await page.waitForURL("**/dashboard");
};

const requestCourse = async (page: Page, subject: string) => {
  await page.goto("/generate");
  await page.locator("#subject").fill(subject);
  await page.locator("form button[type=submit]").click();
};

const generate = async (page: Page, subject: string) => {
  await requestCourse(page, subject);
  await page.getByRole("button", { name: "Find videos" }).click();
};

const expectFiveTopicCourse = async (page: Page, subject: string) => {
  await page.waitForURL("**/courses/course-*", { timeout: 60_000 });
  await expect(page.getByRole("heading", { name: `${subject} Learning Path` })).toBeVisible();
  for (let part = 1; part <= 5; part++) {
    await expect(page.getByRole("button", { name: `${subject} part ${part}` })).toBeVisible();
  }
};

const topicButtons = (page: Page) => page.getByRole("navigation", { name: "Topics" }).getByRole("button");

const courseCount = async (page: Page) => {
  const token = await page.evaluate(() => localStorage.getItem("token"));
  const response = await page.request.get("/api/v1/content/course-path/mine", {
    headers: { Authorization: `Bearer ${token}` },
  });
  return (await response.json()).userCoursePaths.createdCoursePaths.length;
};

test("a new learner signs up and generates a course", async ({ page }) => {
  await signUp(page);
  await generate(page, "Python");
  await expect(page.getByText(/[1-4] of 5 done/)).toBeVisible();
  await expectFiveTopicCourse(page, "Python");
  await expect(page.locator('iframe[src*="youtube-nocookie.com/embed/"]')).toBeVisible();
});

test("a failed generation is explained and can be tried again", async ({ page }) => {
  await signUp(page);
  await requestCourse(page, "fail this one");
  await expect(page.getByText(/could not be generated/)).toBeVisible();
  await generate(page, "Cooking");
  await expectFiveTopicCourse(page, "Cooking");
});

const playing = (page: Page) => page.locator('iframe[src*="youtube-nocookie.com/embed/"]').getAttribute("src");

test("a second learner is offered the course and can switch videos", async ({ page, browser }) => {
  await signUp(page);
  await generate(page, "Astronomy");
  await expectFiveTopicCourse(page, "Astronomy");
  const original = await playing(page);

  const second = await (await browser.newContext()).newPage();
  await signUp(second);
  await requestCourse(second, " astronomy ");
  await expect(second.getByText("This course already exists")).toBeVisible();
  await second.getByRole("link", { name: "View Course" }).click();
  await second.getByRole("button", { name: /enroll/i }).click();
  await second.getByRole("button", { name: "Try another video" }).click();
  await expect.poll(() => playing(second)).not.toBe(original);
  const chosen = await playing(second);
  await second.reload();
  expect(await playing(second)).toBe(chosen);

  await page.reload();
  expect(await playing(page)).toBe(original);
});

test("videos that disappear are replaced", async ({ page }) => {
  await signUp(page);
  await generate(page, "Vanishing");
  await expectFiveTopicCourse(page, "Vanishing");
  const original = await playing(page);
  await expect(async () => {
    await page.reload();
    // Without a working video there is no player for a moment
    const current = await page.locator('iframe[src*="youtube-nocookie.com/embed/"]').getAttribute("src", { timeout: 2000 });
    expect(current).not.toBe(original);
  }).toPass({ timeout: 60_000, intervals: [3000] });
  await expect(page.getByText("Chosen by the fake provider")).toBeVisible();
});

test("the learner decides about the topics before videos are searched", async ({ page }) => {
  await signUp(page);
  await requestCourse(page, "Botany");
  await expect(page.getByRole("heading", { name: "Review the topics" })).toBeVisible();
  await page.evaluate(() => localStorage.removeItem("generationRequest")); // like on another device
  await page.reload();
  await page.getByRole("button", { name: "Remove Botany part 2" }).click();
  await page.getByRole("button", { name: "Move Botany part 5 up" }).click();
  await page.getByRole("button", { name: "Find videos" }).click();
  await page.waitForURL("**/courses/course-*", { timeout: 60_000 });
  await expect(topicButtons(page)).toHaveText([/Botany part 1/, /Botany part 3/, /Botany part 5/, /Botany part 4/]);
});

test("a copied course is private and can be changed without changing the original", async ({ page, browser }) => {
  await signUp(page);
  await generate(page, "Geology");
  await expectFiveTopicCourse(page, "Geology");
  const original = page.url();

  const second = await (await browser.newContext()).newPage();
  await signUp(second);
  await second.goto(original);
  await second.getByRole("button", { name: "Copy and edit" }).click();
  await second.getByLabel("Title").fill("Rocks for me");
  await second.getByRole("button", { name: "Remove Geology part 1" }).click();
  await second.getByRole("button", { name: "Add a topic" }).click();
  await second.getByRole("textbox", { name: "Topic 5", exact: true }).fill("Volcanoes");
  await second.getByRole("button", { name: "Save changes" }).click();
  await expect(second.getByRole("heading", { name: "Rocks for me" })).toBeVisible();
  await expect(second.getByText(/Only you can see this course/)).toBeVisible();
  await second.getByRole("button", { name: "Volcanoes" }).click();
  await expect(second.getByText(/looking for a video/)).toBeVisible();
  const copy = second.url();
  expect(copy).not.toBe(original);

  await expect(async () => {
    await second.reload();
    await second.getByRole("button", { name: "Volcanoes" }).click({ timeout: 2000 });
    expect(await second.locator('iframe[title="Volcanoes"]').count()).toBe(1);
  }).toPass({ timeout: 90_000, intervals: [3000] });

  await page.reload();
  await expectFiveTopicCourse(page, "Geology");
  await page.goto(copy);
  await expect(page.getByText("Course path not found")).toBeVisible();
});

test("a course survives the worker being killed", async ({ page }) => {
  test.setTimeout(300_000); // the dead worker's claim has to run out first
  await signUp(page);
  await generate(page, "Chess");
  await expect(page.getByText(/[23] of 5 done/)).toBeVisible(); // checked every 4 seconds, so either may be seen
  execSync(KILL_WORKER, { stdio: "inherit" });
  execSync(START_WORKER, { stdio: "inherit" });

  await page.reload();
  await expect(page.getByText(/[2-5] of 5 done/)).toBeVisible();
  await page.waitForURL("**/courses/course-*", { timeout: 200_000 });
  await expectFiveTopicCourse(page, "Chess");
  expect(await courseCount(page)).toBe(1);
});

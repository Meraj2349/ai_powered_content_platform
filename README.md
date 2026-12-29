# SkillMate AI

Tell it what you want to learn and your level. It plans the topics with Gemini, lets you change them, finds the best YouTube video for each one, and turns them into a course you can follow, track, edit and review.

| Part | Stack | Folder |
| --- | --- | --- |
| Web app | React 19, TypeScript, Vite, Tailwind | `Front-End/skillmate-frontend` |
| API | Spring Boot 3.5, Java 21 | `backend` |
| Course worker | Python, FastAPI, Gemini, YouTube Data API | `ai-analyzer` |
| Database | MongoDB, used only by the API | |

## Architecture

```
web app ──> API ──> MongoDB
             ▲
             │ claim a job, save each topic, complete
           worker ──> Gemini, YouTube Data API
```

- **The API owns all data.** The worker has no database access. It asks the API for a job and sends results back over `/internal`, protected by a shared key. [contracts](contracts) has an example of every message, and tests on both sides read them.
- **Generation survives restarts.** A worker claims a job for two minutes at a time and saves every finished topic. If it dies, the next attempt continues from there. A job fails after three attempts.
- **Learners approve the topics first.** After planning, a job waits up to seven days for its learner, who can rename, reorder, add and remove topics. No video is searched before that. Each user can start 10 plans a day.
- **Video searches are scarce.** YouTube allows about 100 a day and each topic takes one. When they run out, jobs wait until midnight Pacific time. Users can generate one course at a time and `MAX_COURSES_PER_DAY` a day. Existing courses for the same subject and level are offered first, and search results are reused for 29 days.
- **Videos are looked after.** Each topic keeps up to five videos, and learners can switch between them for themselves. The worker checks all videos weekly. One that fails two checks a day apart is no longer shown, and the topic's next video takes over. A topic with none left gets a new search, at most `MAX_REPAIR_SEARCHES_PER_DAY` a day.
- **Courses belong to someone.** Generated courses are public. Their creator can edit them until somebody else enrolls. Anyone can copy a course; the copy is private until its owner publishes it. Topics added without a link to a video share the searches for replacements, and each user can add `MAX_ADDED_TOPICS_PER_DAY` of them a day.
- **Providers can be replaced.** Generation depends only on the interfaces in `ai-analyzer/src/generation/ports.py`. `GENERATION_PROVIDER=fake` swaps in made-up courses that need no keys.

The web app polls `GET /api/v1/content/course-path/generate/status/{requestId}` for progress.

## Run it with Docker

```bash
cp .env.example .env    # then fill in the required values, or set GENERATION_PROVIDER=fake
docker compose up --build
```

Open http://localhost:8080. Verification emails aren't really sent; read them at http://localhost:8025.

## Run it without Docker

You need Java 21, Node 22, Python 3.11, and MongoDB on `localhost:27017`. Fill in `.env` as above. An SMTP server on port 1025, such as [Mailpit](https://mailpit.axllent.org), catches the verification emails.

```bash
# API with the web app, on port 8080
cd backend
./start-with-frontend.sh

# Course worker, on port 8000
cd ai-analyzer
python -m venv venv && source venv/bin/activate
pip install -r requirements.txt
set -a && source ../.env && set +a
API_BASE_URL=http://localhost:8080 uvicorn src.api_config.main:app --port 8000

# Optional: web app with hot reload, on port 5173
cd Front-End/skillmate-frontend
npm ci --ignore-scripts && npm run dev
```

## Make the first admin

Sign up, then run this in `mongosh`. After that, admins can promote others from the Admin page.

```js
use skillmateAiDb
db.user.updateOne({ email: "you@example.com" }, { $addToSet: { roles: "ADMIN" } })
```

## Tests

```bash
cd backend && ./mvnw verify                          # needs MongoDB on localhost:27017
cd ai-analyzer && pip install -r requirements-dev.txt && pytest
cd Front-End/skillmate-frontend && npm run lint && npm test && npm run build

# The whole app in a browser, with made-up courses. Needs a filled-in .env.
docker compose -f docker-compose.yml -f e2e/compose.yml up -d --build
cd e2e && npm ci && npx playwright install chromium && npm test
```

`ai-analyzer/evals/plan_quality.py` plans 20 courses with the real Gemini, to compare results before and after changing a prompt or model. It is run by hand.

The backend tests use, and empty, a database named `skillmate_test`. One browser test takes over two minutes, because it kills the worker and waits for its claim to run out.

### How we change code

1. List the cases the change has to handle.
2. Write one failing test, make it pass, tidy up. Repeat for the next case.
3. Before changing code that has no test, write one that records what it does now.

`ArchitectureTest` fails the build when a controller uses a repository directly, or when code outside `generation` or `video` touches their records.

## Production settings

Run the API with `SPRING_PROFILES_ACTIVE=prod`. These have no default in that profile:

| Variable | Used by | Purpose |
| --- | --- | --- |
| `JWT_KEY`, `REFRESH_TOKEN_KEY` | API | At least 32 bytes each |
| `MONGODB_URI`, `MONGODB_DATABASE_NAME`, `MONGODB_AUTO_INDEX_CREATION` | API | Database |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_AUTH`, `MAIL_STARTTLS` | API | SMTP server |
| `CORS_ALLOWED_ORIGIN_1` | API | Origins allowed to call the API, comma-separated |
| `AI_ANALYZER_BASE_URL` | API | Worker URL, only used to wake it up |
| `ANALYZER_API_KEY` | Both | Shared key for the internal API. Neither starts without it |
| `API_BASE_URL` | Worker | API URL |
| `GEMINI_API_KEY`, `YOUTUBE_API_KEY` | Worker | Google access |

`TRUSTED_PROXY_COUNT` defaults to 1 in that profile, which fits Heroku. Set it to 0 if the API is reachable directly, or users can get around the request limits.

Both Heroku workflows are started by hand from the Actions tab and run every test first. Deploy the API before the worker.

If the web app is hosted separately from the API, build it with `VITE_API_BASE_URL=https://your-api/api/v1`.

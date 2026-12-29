# SkillMate AI

Tell it what you want to learn and your level. It plans the topics with Gemini, finds the best YouTube video for each one, and turns them into a course you can follow, track and review.

| Part | Stack | Folder |
| --- | --- | --- |
| Web app | React 19, TypeScript, Vite, Tailwind | `Front-End/skillmate-frontend` |
| API | Spring Boot 3.5, Java 21 | `backend` |
| Course generator | FastAPI, Gemini, yt-dlp | `ai-analyzer` |
| Database | MongoDB, shared by the API and the generator | |

Generation runs in the background. The API asks the generator to start and gets a request ID. The generator records its progress in the `content_generationJob` collection, and the web app polls `GET /api/v1/content/course-path/generate/status/{requestId}`.

## Run it with Docker

```bash
cp .env.example .env    # then fill in the required values
docker compose up --build
```

Open http://localhost:8080. Verification emails aren't really sent; read them at http://localhost:8025.

## Run it without Docker

You need Java 21, Node 22, Python 3.11, and MongoDB on `localhost:27017`. Fill in `.env` as above. An SMTP server on port 1025, such as [Mailpit](https://mailpit.axllent.org), catches the verification emails.

```bash
# Generator, on port 8000
cd ai-analyzer
python -m venv venv && source venv/bin/activate
pip install -r requirements.txt
uvicorn src.api_config.main:app --port 8000

# API with the web app, on port 8080
cd backend
./start-with-frontend.sh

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
cd Front-End/skillmate-frontend && npm run lint && npm run build
```

The backend tests use, and empty, a database named `skillmate_test`.

## Production settings

Run the API with `SPRING_PROFILES_ACTIVE=prod`. These have no default in that profile:

| Variable | Used by | Purpose |
| --- | --- | --- |
| `JWT_KEY`, `REFRESH_TOKEN_KEY` | API | At least 32 bytes each |
| `MONGODB_URI`, `MONGODB_DATABASE_NAME`, `MONGODB_AUTO_INDEX_CREATION` | API | Database |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_AUTH`, `MAIL_STARTTLS` | API | SMTP server |
| `CORS_ALLOWED_ORIGIN_1` | API | Origins allowed to call the API, comma-separated |
| `AI_ANALYZER_BASE_URL` | API | Generator URL |
| `MONGODB_CONNECTION_STRING`, `MONGODB_DATABASE_NAME` | Generator | The same database as the API |
| `GEMINI_API_KEY` | Generator | Gemini access |
| `ANALYZER_API_KEY` | Both | Shared secret. If it's unset, anyone who can reach the generator can use it |

If the web app is hosted separately from the API, build it with `VITE_API_BASE_URL=https://your-api/api/v1`.

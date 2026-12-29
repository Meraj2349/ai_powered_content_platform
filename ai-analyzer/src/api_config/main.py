"""
FastAPI service that generates course paths.

Generation runs in the background. Its state is tracked in the
content_generationJob collection, which the Spring Boot API reads.
"""

import os
import secrets
import time
import uuid
from typing import Optional

from dotenv import load_dotenv
from fastapi import BackgroundTasks, FastAPI, Header, HTTPException, status
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

# Must run before anything below reads the environment
load_dotenv()

from src.course_path_generator.main_course_creator import create_complete_course
from src.db.mongo_client import get_database

# Collection names, shared with the Spring Boot entities
COURSE_COLLECTION = "content_coursePath"
TOPIC_COLLECTION = "content_topic"
JOB_COLLECTION = "content_generationJob"
USER_COLLECTION = os.getenv("USER_COLLECTION", "user")
PROGRESS_COLLECTION = os.getenv("PROGRESS_COLLECTION", "content_userCourseProgress")


def _now_ms() -> int:
    return int(time.time() * 1000)


def _update_job(request_id: str, **fields) -> None:
    """Best effort: failing to report progress must not abort the generation."""
    try:
        get_database()[JOB_COLLECTION].update_one(
            {"_id": request_id}, {"$set": {**fields, "updatedAt": _now_ms()}}
        )
    except Exception as e:
        print(f"⚠️ Could not update job {request_id}: {e}")


def _persist_course_path(generation_result: dict, subject: str, difficulty: str, email: Optional[str] = None) -> str:
    """Store a generated course in the shape the Spring Boot entities expect.

    Returns the course ID. Raises if the course can't be stored.
    """
    db = get_database()
    data = generation_result["data"]
    course_meta = data["coursePath"]

    topic_documents = []
    for t in data["topics"]:
        video = t.get("videoInfo", {})
        topic_documents.append({
            "_id": t["id"],
            "name": t.get("name"),
            "description": t.get("description"),
            "videoInfo": {key: video.get(key) for key in ("youtubeUrl", "title", "startTime", "endTime")},
            "prerequisites": t.get("prerequisites", []),
            "estimatedTimeMin": _estimated_minutes(video),
            "tags": t.get("tags", []),
        })
    topic_ids = [doc["_id"] for doc in topic_documents]

    user = db[USER_COLLECTION].find_one({"email": email}) if email else None
    user_id = user["_id"] if user else None
    course_id = course_meta["id"]
    now = _now_ms()

    db[TOPIC_COLLECTION].insert_many(topic_documents)
    db[COURSE_COLLECTION].insert_one({
        "_id": course_id,
        "creatorId": user_id,
        "title": course_meta.get("title", f"{subject} Learning Path"),
        "description": course_meta.get("description"),
        "targetLevel": course_meta.get("targetLevel", difficulty),
        "createdAt": now,
        "createdBy": (user or {}).get("firstName") or "SkillMate AI",
        "topics": topic_ids,
        "reviews": [],
        "averageRating": None,
    })

    # The creator is enrolled in their own course
    if user_id:
        db[PROGRESS_COLLECTION].insert_one({
            "_id": f"progress-{uuid.uuid4()}",
            "userId": user_id,
            "coursePathId": course_id,
            "startedAt": now,
            "readiness": 0,
            "progress": [{"topicId": tid, "isCovered": False, "lastUpdated": now} for tid in topic_ids],
        })
        db[USER_COLLECTION].update_one(
            {"_id": user_id},
            {"$addToSet": {"createdCoursePaths": course_id, "enrolledCoursePaths": course_id}},
        )
    print(f"📦 Stored course {course_id} with {len(topic_ids)} topics")
    return course_id


def _estimated_minutes(video: dict) -> Optional[int]:
    seconds = (video.get("endTime") or 0) - (video.get("startTime") or 0)
    return max(1, round(seconds / 60)) if seconds > 0 else None


def _background_generate_and_store(subject: str, difficulty: str, request_id: str, email: Optional[str] = None):
    """Generate and store a course, recording the outcome on the job."""
    print(f"🛠️ Generation started for request {request_id}")
    try:
        _update_job(request_id, status="RUNNING")
        result = create_complete_course(
            subject=subject,
            difficulty_level=difficulty,
            on_progress=lambda done, total: _update_job(request_id, completedTopics=done, totalTopics=total),
        )
        if not result.get("success"):
            raise RuntimeError(result.get("error") or "unknown error")
        course_id = _persist_course_path(result, subject, difficulty, email)
        _update_job(request_id, status="COMPLETED", coursePathId=course_id)
    except Exception as e:
        # Details stay in the log: provider errors aren't meant for end users
        print(f"❌ Generation failed for request {request_id}: {e}")
        _update_job(request_id, status="FAILED", error="The course could not be generated. Please try again later.")


# Initialize FastAPI app
app = FastAPI(
    title="Skill mate ai analyzer API",
    description="API to create complete learning courses with AI-analyzed YouTube videos",
    version="1.0.0"
)

# Configure CORS
cors_origins = os.getenv('CORS_ORIGINS', 'http://localhost:3000,http://localhost:8080').split(',')

app.add_middleware(
    CORSMiddleware,
    allow_origins=cors_origins,
    allow_credentials=True,
    allow_methods=["GET", "POST", "PUT", "DELETE"],
    allow_headers=["*"],
)

class CourseRequest(BaseModel):
    subject: str = Field(max_length=200, examples=["Python Programming"])
    difficulty: str = Field(examples=["beginner"])
    email: str | None = None  # Links the course to its creator and seeds their progress


def _check_api_key(provided: Optional[str]) -> None:
    """Require the shared key when ANALYZER_API_KEY is set."""
    expected = os.getenv("ANALYZER_API_KEY")
    if expected and not secrets.compare_digest((provided or "").encode(), expected.encode()):
        raise HTTPException(status_code=401, detail="Invalid API key")


@app.get("/")
async def root():
    """Health check endpoint."""
    return {
        "message": "Course Creator API is running!",
        "status": "healthy",
        "endpoints": {
            "generate_course_path": "POST /api/v1/generate-course-path",
            "health": "GET /api/v1/health",
            "docs": "GET /docs"
        }
    }

@app.get("/api/v1/health")
async def health_check():
    """Health check endpoint."""
    return {
        "status": "healthy",
        "service": "Course Creator API",
        "version": "1.0.0"
    }

@app.post("/api/v1/generate-course-path", status_code=status.HTTP_202_ACCEPTED)
def create_course_endpoint(
    request: CourseRequest,
    background_tasks: BackgroundTasks,
    x_api_key: Optional[str] = Header(default=None),
):
    """Accept a generation request and process it in the background."""
    _check_api_key(x_api_key)

    subject = request.subject.strip()
    difficulty = request.difficulty.strip().lower()
    valid_difficulties = ["beginner", "intermediate", "advanced"]
    if difficulty not in valid_difficulties:
        raise HTTPException(status_code=400, detail=f"Invalid difficulty level. Must be one of: {', '.join(valid_difficulties)}")
    if not subject:
        raise HTTPException(status_code=400, detail="Subject cannot be empty")

    request_id = str(uuid.uuid4())
    now = _now_ms()
    try:
        get_database()[JOB_COLLECTION].insert_one({
            "_id": request_id,
            "userEmail": request.email,
            "subject": subject,
            "difficulty": difficulty,
            "status": "PENDING",
            "completedTopics": 0,
            "totalTopics": 0,
            "createdAt": now,
            "updatedAt": now,
        })
    except Exception as e:
        # Without the database the result could never be stored, so refuse up front
        print(f"❌ Could not create job: {e}")
        raise HTTPException(status_code=503, detail="Database unavailable")

    background_tasks.add_task(_background_generate_and_store, subject, difficulty, request_id, request.email)
    return {
        "success": True,
        "requestId": request_id,
        "status": "accepted",
        "message": "Course generation started",
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host=os.getenv("HOST", "0.0.0.0"), port=int(os.getenv("PORT", "8000")))

"""Runs the course worker, with a health endpoint to check on it and to wake it up."""
import os
import threading
from contextlib import asynccontextmanager

from dotenv import load_dotenv
from fastapi import FastAPI

from src.generation.config import build_worker

load_dotenv()


@asynccontextmanager
async def lifespan(app: FastAPI):
    worker = build_worker(os.environ)
    stop = threading.Event()
    # A daemon, so stopping the process never waits for a course: the next attempt continues it
    threading.Thread(target=worker.run, args=(stop,), daemon=True).start()
    yield
    stop.set()


app = FastAPI(title="SkillMate AI course worker", lifespan=lifespan)


@app.get("/")
@app.get("/api/v1/health")
def health():
    return {"status": "healthy", "service": "Course worker"}

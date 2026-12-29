import re
from typing import List

from src.course_path_generator.gemini_client import generate_text

MAX_TOPICS = {"beginner": 15, "intermediate": 25, "advanced": 50}


def generate_learning_topics(subject: str, difficulty_level: str) -> List[str]:
    level = difficulty_level.lower()
    if level not in MAX_TOPICS:
        raise ValueError(f"Difficulty level must be one of: {', '.join(MAX_TOPICS)}")

    prompt = f"""You are an expert curriculum designer. Generate a comprehensive list of topics for learning {subject} at the {level} level.

Instructions:
- Provide ONLY a numbered list of topics
- Each topic should be specific and actionable
- Topics should be ordered from foundational to more complex within the {level} level
- For {level} level, ensure topics are appropriate for someone at this skill level
- Do not include any explanations, introductions, or additional text
- Each line should contain only: "1. Topic Name" format
- Keep number of topics under {MAX_TOPICS[level]}

Subject: {subject}
Difficulty Level: {level.capitalize()}

Topics:"""

    topics = _parse_gemini_response(generate_text(prompt))[: MAX_TOPICS[level]]
    if not topics:
        raise ValueError("Gemini did not return any topics")
    return topics


def _parse_gemini_response(response: str) -> List[str]:
    """Extract topic names from a numbered list ("1. Topic" or "1) Topic")."""
    topics = []
    for line in response.splitlines():
        match = re.match(r"^\s*\**\d+\s*[.)]\s*(.+)$", line)
        if match:
            topic = match.group(1).replace("**", "").strip()
            if topic:
                topics.append(topic)
    return topics

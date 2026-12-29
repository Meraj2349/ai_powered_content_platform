#!/bin/bash
# Runs the API with the bundled React app on http://localhost:8080.
# Needs MongoDB on localhost:27017 and a .env file in the repository root.
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f ../.env ]; then
    echo "Missing .env: copy .env.example to .env in the repository root and fill it in" >&2
    exit 1
fi
set -a
source ../.env
set +a

exec ./mvnw clean spring-boot:run -Pfrontend

# TruthTrack — Milestone 1 Foundation

**Investigate. Correlate. Verify.**

This repository is the first implementation milestone: a modular Spring Boot backend, React + TypeScript frontend, isolated PostgreSQL 16 database, and local Ollama configuration.

It is a foundation, not the completed TruthTrack research platform. Research providers, authentication, evidence extraction, claim analysis, medical workflows, citation validation, reports, and monitoring are later milestones.

## Requirements

- Java 21
- Maven 3.9+
- Node.js 20+ (Node 26 is acceptable for this Vite setup)
- npm
- Docker Desktop + Docker Compose
- Ollama with `qwen3:4b` (already installed in the development environment)

## Important isolation choices

- TruthTrack backend: `http://localhost:8081`
- TruthTrack frontend: `http://localhost:5174`
- TruthTrack PostgreSQL: host port `5433`, container port `5432`
- Existing Ollama: `http://localhost:11434`
- ResumeLens ports and database are not modified.

The Compose file creates a separate PostgreSQL 16 container. It does not attach to, rename, or modify the ResumeLens container.

## 1. Configure local environment

From this directory:

```bash
cp .env.example .env
```

The example password is for local development only. Change it before using this setup beyond your own machine. Do not commit `.env`.

## 2. Start the isolated database

```bash
docker compose up -d postgres
docker compose ps
docker compose logs postgres
```

Wait until the database reports healthy.

## 3. Run the backend

In Terminal window 1 (from the TruthTrack project root):

```bash
set -a
source .env
set +a
cd backend
mvn spring-boot:run
```

This exports the local `.env` values to the backend process. If you keep the example values unchanged, the defaults in `application.yml` also match.

Backend health check:

```bash
curl -i http://localhost:8081/api/v1/health
```

Expected response body:

```json
{"status":"UP","application":"TruthTrack API","version":"0.1.0"}
```

## 4. Run the frontend

In Terminal window 2:

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5174`.

The frontend checks the backend health endpoint. If the backend is not running, the UI reports that clearly.

## 5. Verify Ollama

```bash
curl http://localhost:11434/api/tags
ollama run qwen3:4b "Reply with exactly: TRUTHTRACK MODEL TEST OK"
```

The backend's Ollama URL and model name are configured through environment variables. This milestone verifies configuration only; the application does not yet call the model for research or analysis.

## 6. Run tests

Backend:

```bash
cd backend
mvn test
```

Frontend:

```bash
cd frontend
npm install
npm test
```

## Configuration

Backend configuration is in `backend/src/main/resources/application.yml`.
Database schema is managed by Flyway in `backend/src/main/resources/db/migration/`.
Frontend configuration is in `frontend/.env.example`.

## Stop the TruthTrack database

```bash
docker compose down
```

This stops only the TruthTrack PostgreSQL container. It does not remove its data volume. To intentionally delete the TruthTrack database volume, use `docker compose down -v` — this is destructive and should not be used casually.

## Current scope and next milestone

Milestone 1 provides:
- Project structure and local configuration
- Spring Boot startup and health endpoint
- React + TypeScript + Vite startup
- Isolated PostgreSQL 16 service
- Flyway baseline migration
- Ollama endpoint/model configuration
- Basic backend and frontend tests

Milestone 2 will add the core domain model, persistence repositories, API error conventions, and architecture boundaries. Authentication and user data isolation are implemented in a later dedicated milestone before private investigation data is exposed.

## Security notes

- Never commit `.env` or API keys.
- Do not expose PostgreSQL or Ollama publicly.
- The example database password is not production-safe.
- No authentication is implemented in this milestone. Do not deploy this foundation as a public multi-user service.

# TruthTrack — Evidence Intelligence & Claim Verification Platform

**Live Demo:** [https://truth-track.vercel.app](https://truth-track.vercel.app) *(1-click **Try Live Demo** or Sign in with Google)*

TruthTrack is a full-stack RAG claim-verification engine that verifies factual, scientific, and medical claims against live web sources, peer-reviewed literature, clinical trials, and user-uploaded PDFs (including scanned PDFs via 300 DPI Tesseract OCR) — enforcing verbatim quote grounding to eliminate hallucinated citations.

## Architecture

~~~mermaid
flowchart LR
    U["React 19 + TypeScript<br/>Vercel Proxy"] -->|Same-Origin /api & /oauth2| API["Spring Boot 3.5 / Java 21<br/>Render Oregon"]
    API --> DB[("PostgreSQL 16 + Flyway<br/>Neon US West 2")]
    API --> QP["Stage 1: Temporal Query Planner<br/>Gemini 3.5 Flash-Lite"]
    QP --> RET["Parallel Multi-Source Retrieval<br/>Tavily · Wikipedia · Europe PMC · Crossref · ClinicalTrials"]
    API --> OCR["PDF Pipeline<br/>Apache PDFBox + 300 DPI Tesseract OCR"]
    RET --> SC["Stage 2: 5-Thread Isolated Passage Scorer<br/>Verbatim Quote Verification"]
    OCR --> SC
    SC --> SYN["Stage 3: Verdict & Contradiction Synthesizer<br/>Structured JSON Report"]
    SYN --> DB
~~~

## Key Engineering Highlights
- **3-Stage Temporal RAG Pipeline:** Anchors query planning, isolated passage scoring, and verdict synthesis to `LocalDate.now()` so outdated press releases are classified as `NEUTRAL` rather than falsely contradicting newer releases.
- **Anti-Hallucination Verbatim Grounding:** Every `SUPPORTS` / `CONTRADICTS` citation is programmatically verified against the raw retrieved passage text; ungrounded quotes are automatically downgraded to `NEUTRAL`.
- **High-Throughput Concurrency:** Parallel provider retrieval (`CompletableFuture`), 5-thread isolated Gemini passage scoring, parallelized JDBC persistence, and co-located Oregon Render ↔ Neon US West 2 (~2 ms DB latency).
- **Document & OCR Verification:** Supports PDFs up to 100 pages / 25 MB via Apache PDFBox with automatic 300 DPI Tesseract OCR fallback for scanned pages.
- **Production Auth & Security:** Google OAuth2 + email OTP verification (Brevo HTTPS API), 7-day persistent HTTP-only session cookies, CSRF cookie optimization, and 1-click **Try Live Demo**.

## Tech Stack
- **Backend:** Java 21, Spring Boot 3.5, Spring Security (OAuth2 + Session/CSRF), PostgreSQL 16, Flyway, JdbcTemplate/JPA, Apache PDFBox, Tesseract OCR
- **AI & Retrieval:** Gemini (`gemini-3.5-flash-lite`), Tavily Web Search, Wikipedia API, Europe PMC, Crossref, ClinicalTrials.gov
- **Frontend:** React, TypeScript, Vite, Day/Night Editorial UI, Markdown report export
- **Deployment:** Vercel (frontend + same-origin proxy), Render Oregon (Docker backend), Neon US West 2 (PostgreSQL)

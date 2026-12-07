# TruthTrack

**Live Demo:** https://truth-track.vercel.app

**Evidence-first AI claim verification platform.** Every verdict (`SUPPORTED`, `PARTIALLY_SUPPORTED`, `CONTRADICTED`, `MIXED_EVIDENCE`, `INSUFFICIENT_EVIDENCE`) is grounded in retrieved external sources or uploaded PDF documents with verbatim quote verification, contradiction detection, and explicit uncertainty.

## Key Capabilities

- **Parallel Multi-Source Retrieval:** Queries **Tavily Web Search**, **Wikipedia**, **Europe PMC (PubMed/MEDLINE)**, **Crossref**, and **ClinicalTrials.gov v2** concurrently using `CompletableFuture`, with category-aware routing and credibility pre-ranking.
- **Hybrid LLM Router:** Uses **Gemini 2.5 Flash** (structured JSON output) when `GEMINI_API_KEY` is configured, with automatic fallback to local **Ollama (`qwen3:4b`)** for zero-cost offline resilience.
- **Anti-Hallucination Grounding:** Scores each retrieved passage in isolation, deterministically verifies every extracted quote as a verbatim substring in Java, detects cross-source contradictions, and enforces medical safety notices on health claims.
- **Hybrid PDF & Scanned OCR Verification:** Supports PDF uploads up to **100 pages / 25 MB** using **Apache PDFBox** for instant text extraction with automatic **300 DPI grayscale Tesseract LSTM OCR** fallback on scanned/image-only pages and exact `Page N` citations.
- **Production Auth & Persistence:** Spring Security session authentication, **Sign in with Google (OAuth2)**, BCrypt-hashed 6-digit **Gmail SMTP OTP** email verification and password reset, and a **Flyway**-versioned **PostgreSQL** schema (`JSONB` analyses, deduplicated sources, per-user isolation).
- **Editorial Research UI:** React + TypeScript workspace with live 4-stage verification progress, instant claim search/filtering, proportional Evidence Balance Bar, interactive report tabs, 1-click **Copy Summary** / **Export Markdown**, and time-aware **Day / Night** theming.

## Tech Stack

| Layer | Technologies |
| --- | --- |
| **Backend** | Java 21, Spring Boot, Spring Security, OAuth2 Client, Spring Mail, Flyway, PostgreSQL 16 |
| **AI & Retrieval** | Gemini 2.5 Flash API, Ollama (`qwen3:4b`), Tavily API, Wikipedia API, Europe PMC, Crossref, ClinicalTrials.gov |
| **Document / OCR** | Apache PDFBox 3.0.3, Tesseract 5.5 LSTM OCR (300 DPI grayscale) |
| **Frontend** | React, TypeScript, Vite |

## Local Setup

### Prerequisites
- Java 21 & Maven
- Node.js 20+
- Docker (for PostgreSQL)
- Optional: [Ollama](https://ollama.com) (`ollama pull qwen3:4b`) and Tesseract (`brew install tesseract`)

### 1. Start PostgreSQL
```bash
docker compose up -d

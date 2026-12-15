# ADR 0001: Greenfield foundation

Status: accepted for S0.1 bootstrap; product design decisions remain subject to owner review.

Build Jelly AI as a greenfield monorepo, independent of MindBridge code and data, for a single-owner Private Alpha. Use a modular monolith with Java 21, Spring Boot, Maven, React/TypeScript/Vite, PostgreSQL, Flyway and Docker Compose. Start with local-only services and no product domains; implement vertical slices as contracts become ready.

This keeps deployment and consistency simple at the cost of independent scaling and requires deliberate module boundaries. PostgreSQL and explicit migrations add operational setup but keep schema changes reviewable. Owner review of proposed v0.2 decisions, provider compatibility, privacy and real-data gates remain open. No multi-instance or production security guarantees are implied by the bootstrap.

# Jelly AI development rules

Jelly AI is a private, single-owner AI companion. The [v0.2 design](docs/specs/jelly_ai_design_v02/00_README.md) identifies canonical sources and distinguishes confirmed, proposed and unverified decisions.

Find the active task in [Implementation Status](docs/IMPLEMENTATION_STATUS.md). Load its context and confirm it is Ready before implementing:

- [Context Guide](docs/engineering/CONTEXT_GUIDE.md)
- [Development Workflow](docs/engineering/DEVELOPMENT_WORKFLOW.md)
- [Engineering Standards](docs/engineering/ENGINEERING_STANDARDS.md)
- [Test Strategy](docs/engineering/TEST_STRATEGY.md)

Follow behavior-first RED/GREEN/REFACTOR, verify the slice at its boundaries and record actual evidence and limitations. If sources conflict or an applicable decision is open, stop the affected implementation, record the impact and seek owner resolution. Only the owner can approve changes to product rules, contracts or proposed decisions.

Keep credentials server-side and out of source, bundles, logs and context. Use synthetic data and mock providers while real-data use is blocked. Preserve owner changes and database data. Stop at the task boundary, including any explicit no-implementation, no-commit or no-push condition.

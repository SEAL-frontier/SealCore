# CLAUDE.md

[AGENTS.md](AGENTS.md) is the single source of truth for this repository: build/test/run commands,
toolchain quirks, architecture and module rules, config/language conventions, and git/PR format.
Read it before changing anything. This file intentionally does not duplicate it, so the two cannot drift.

## Claude-only notes

- Commit messages: body, then a blank line, then `Co-Authored-By: Claude Code <noreply@anthropic.com>`.
- PR descriptions end with `🤖 Generated with Claude Code`.
- Keep every Java change `--release 21` safe (JDK 25 toolchain), route all scheduling through
  `SealScheduler`, and keep unit tests pure JUnit 5 with no MockBukkit.
- Scope commits per phase/module and run `./gradlew build` before each commit.

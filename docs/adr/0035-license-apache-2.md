# 0035 · License: Apache 2.0 for the whole repository

## Status

Accepted (owner 2026-12-05, Q221)

## Date

2026-12-05

## Context

The repository had no `LICENSE`, so the POMs published through JitPack (root `build.gradle.kts`, `gradle-plugin/build.gradle.kts`) had no `<licenses>` element (Q221), and the Go modules `rt`, `bind` and `gokt` had no license on the Go proxy. The owner wants the same license as Kotlin. Kotlin (compiler, stdlib, `kotlin-compiler-embeddable`) is Apache 2.0; the only other third-party dependency, `golang.org/x/tools` in `bind/`, is BSD-3 and compatible.

## Decision

- **Apache License 2.0** for everything in the repository: compiler modules, CLI, Gradle and IntelliJ plugins, stdlib, `rt`, `bind`, `launcher` and the generated `gokt/`.
- `LICENSE` (verbatim text from apache.org) at the root and a copy in each Go module (`rt/`, `bind/`, `gokt/`): a module zip on the Go proxy holds only its own directory. `scripts/launcher-sync.sh` copies the root `LICENSE` into `gokt/`, so `launcherCheck` keeps it in sync.
- **No `NOTICE` file**: downstream binaries that link `rt` only have to carry the license text.
- Both POM blocks declare `The Apache License, Version 2.0`.
- Generated Go output belongs to the user and is not covered by gokotlin's license (stated in the README).
- Code copied or adapted from the Kotlin repository keeps its copyright header (as S0-03 already required for the stdlib).

## Consequences

- JitPack and later Maven Central (S8-16) artifacts carry a license; pkg.go.dev shows `rt`, `bind` and `gokt` as Apache-2.0.
- Changing the root `LICENSE` needs the copies in `rt/` and `bind/` updated by hand; `gokt/` follows through `launcherSync`.

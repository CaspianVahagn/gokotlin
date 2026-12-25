# P-493 · A gokt that is newer than the `rt` in `go.mod` says so

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling) |
| Depends on | — |
| Route | scout |
| Spec | docs/release.md; docs/ide.md |

## Goal
`gokt build` / `run` / `test` with an older `rt` in `go.mod` than the compiler names the mismatch and the command that fixes it, instead of an internal compiler error.

## Evidence (2026-12-25, gokt 0.19.0-alpha, `rt v0.17.0-alpha`; GK-130)
```kotlin
fun head(p: ByteArray, n: Int): ByteArray = p.copyOfRange(0, n)
fun main() { println(head(ByteArray(4), 2).size) }
```
`internal error: the compiler generated Go that does not type-check (a gokotlin bug, not a problem of your sources): ... undefined: rt.CheckCopyRange`. Only `gokt doctor` names the cause (`launcher/src/main/kotlin/Readiness.kt:234`). Everyone who updates `gokt` alone gets this, and every pipeline that a newer genki builder image compiles.

## Scope
- in: the check before the compile (or at the latest when the type check fails), in the native launcher, the JVM CLI and the Gradle plugin; it compares the required version of `rt` with the compiler's; the message has both versions and `go get github.com/CaspianVahagn/gokotlin/rt@v<version>`
- in: decide error or warning: an older `rt` is an error, a newer one a warning; `replace` with a local checkout is not checked
- out: changing `go.mod` without being asked (`doctor --fix` does it)

## Acceptance criteria
- [x] Launcher and CLI tests: older `rt`, equal, newer, `replace`, no `rt` line; the launcher and the JVM CLI print the same
- [x] Gradle plugin test: the same message
- [x] No measurable cost for an unchanged build
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. The check is in the native launcher only (`launcher/src/main/kotlin/RtCheck.kt`, called in `buildThroughRequest` after `prepareGoMod`, after the up-to-date shortcut): `gokt-jvm` and the Gradle plugin run that binary, so all three print the same. An older `rt` is an error, a newer one a warning; not checked: `replace`, a `go.work` that replaces or uses `rt`, no `require` line. `readRtRequire` (also `gokt doctor`) read a `replace ( ... )` block line as version `=>`; fixed. Tests: `RtCheckTest` (launcher), `RtVersionTest` (cli), one in `GokotlinPluginTest`. `gokt/` regenerated (`launcherSync`). docs/dialect.md, Testing section preamble.

Verification: `goldenTest` 796 passed, `:compiler:backend:test`, `:cli:test`, `launcherCheck`, `-p gradle-plugin check`, all green.

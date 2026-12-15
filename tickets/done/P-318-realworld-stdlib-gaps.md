# P-318 · Stdlib gaps from gokt-realword: `toString()` of StringBuilder / Exception, `MutableSet.addAll`, `n * Millisecond` with a member import, non-null `GoError.message` (RW-05, RW-06, RW-08, RW-12)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword findings, from P-313) |
| Depends on | — |
| Route | scout (stdlib + small codegen/diagnostic text) |
| Spec | docs/dialect.md, ADR-0038 (stdlib ext sources) |

## Goal
Four papercuts of the port compile as a Kotlin user expects.

## Problem
- RW-05: `"x$sb"` (sb: StringBuilder) → `unsupported: value of type kotlin.text.StringBuilder in a string template (toString of other types is S3-12)`; `e.toString()` (e: Exception) → `call to kotlin.Exception.toString has no Go mapping`. The first message names a spec id instead of what to write.
- RW-06: `val s = HashSet<Long>(); s.addAll(listOf(1L))` is an unresolved reference (`MutableSet.addAll`, probably also `removeAll` / `retainAll`).
- RW-08: `50 * Millisecond` with only `import go.time.Millisecond` → `None of the following candidates is applicable: fun times(other: Int)`. With `import go.time.*` it works. dialect.md says `n * Second` works.
- RW-12: `GoError.message` is `String?`; every use needs `?: ""` and generates six lines of Go although `err.Error()` never returns nil.

## Scope
- in: StringBuilder in templates / `toString()`; `Throwable.toString()` (JVM format: `<qualified or simple class name>: <message>`, decide and document); `MutableSet.addAll/removeAll/retainAll` (and `MutableCollection` if cheap); RW-08 either make the operator visible with the member import (where is `Int.times(Duration)` declared?) or fix the docs + diagnostic hint; `GoError.message: String` non-null.
- in: messages that name what to write instead of a spec id only (for the template case).
- out: everything else from P-313.

## Deliverables
- stdlib (`stdlib/src/...`), backend where needed; golden cases (one per item or one combined `realworld_stdlib_gaps`)
- docs/dialect.md + docs site (`guide/` strings, collections, errors pages; `reference/agents.mdx`)

## Acceptance criteria
- [x] each of the four snippets above compiles and prints the expected value in a golden
- [x] `e.message` on a `GoError` is `String` and generates `e.Error()`-like Go without a nil dance
- [x] `./gradlew :stdlib:checkStdlib` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-15
- Summary: RW-05 `"x$sb"` of a `StringBuilder` is `"x" + sb.String()` (`Templates.toStringExpr`), `e.toString()` of a stdlib exception is `rt.ToString(e)` (`IrToGo`, same text as a template: `Kind: message` with the simple class name, documented as differing from the JVM's qualified name); the template diagnostic now says what to write instead of naming S3-12. RW-06 `MutableSet.addAll` / `removeAll` / `retainAll` as inline extensions (for loops over the map) returning `Unit` (Q780). RW-08 not fixable by import visibility (the `Int.times(Duration)` extension of the stub package is not brought in by a member import, a Kotlin rule): the compile error now carries a hint (`ImportDiagnostics.numberTimesGoType`: `import go.time.times` or `import go.time.*`), dialect.md and the docs site say so (Q781). RW-12 `GoError.message` is a non-null `String` (`e.Err().Error()`, no `rt.Str(e.Message())`); 14 golden `.go` files and the launcher's `gokt/` (`./gradlew launcherSync`) regenerated; `use_go_closer.kt` tested `e.message != null` (now a warning), changed to `e.message.isNotEmpty()`.
- Deviations from ticket/spec (+ ADR link): `addAll` & co. return `Unit`, not Boolean (Q780); RW-08 is a hint, not visibility (Q781). No ADR.
- Findings / open questions added to docs/open-questions.md: Q780, Q781. Not touched: `launcher/src/main/kotlin/NativeBuild.kt:223` and `Aot.kt:57` now warn (a dead `?:` / `!!`).
- Verification: goldens `realworld_stdlib_gaps` (new, runs), `realworld_times_hint` (new, `.err`) PASS; the 150 golden cases that mention GoError / message / toString / StringBuilder / addAll / durations run, 14 outputs regenerated and re-run green; `./gradlew :stdlib:checkStdlib` green; `./gradlew launcherSync`; docs site rebuilt with `pnpm run publish`.

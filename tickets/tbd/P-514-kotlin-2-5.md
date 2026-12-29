# P-514 · Kotlin 2.5: move the pinned compiler

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | the text ADR (0061) |
| Route | major |
| Spec | ADR-0001, `docs/research/2026-12-kotlin-compiler-embedding.md`, `docs/spec/00-decisions.md` |

## Goal
The pinned Kotlin goes from 2.4.21 to 2.5.x. Kotlin 2.5.0 is released (Maven Central, seen on 2026-12-25). Compiler internals change with every release, so this is a migration, not a version bump (owner, 2026-12-25: a later task).

## Scope
- in: first a spike with a time limit: does `frontend-bridge` compile, how many goldens change, what do the reused IR lowerings do; report before the migration
- in: `gradle/libs.versions.toml`, the Gradle plugin, the provisioned compiler jars of `gokt`, the IntelliJ stubs, the docs that name 2.4.21
- in: compare names and meaning of our `kotlin.text.unicode` (ADR-0061) with the real one. Our stdlib is our own source: the new compiler neither brings that package nor collides with ours
- in: compile time and memory of the compiler before and after (`leakTest`, the benches of the cost plan)
- out: new language features of 2.5 beyond what must not be silently wrong; each gets a ticket

## Acceptance criteria
- [x] Spike report with a go or no-go of the owner
- [ ] Full gate green on 2.5.x, no golden output changed without a reason in the note
- [x] ADR-0001 and the research notes name the changed internals
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

**Compiler part (2026-12-29).** The tooling part (launcher, Gradle and IntelliJ plugin, version numbers) and the full gate are noted separately.

- Summary: the compiler runs on Kotlin 2.5.0. Changed internals: ADR-0001, amendment P-514; the spike: `docs/research/2026-12-kotlin-2-5-spike.md`.
  - `UserCheckers`: Kotlin's `tailrec` checker, which left the common set, runs on the user's files again. Two warnings of ours for value classes: `( )` that reads by name where the order differs, and a typed `equals`.
  - `@JvmInline`, `@JvmStatic`, `@JvmField`, `@JvmOverloads` and `@JvmName` have no effect and give a warning at each use (`JVM_ANNOTATION_WITHOUT_EFFECT` in `UserCheckers`, ADR-0069). The first version gave `@JvmInline` the JVM's rules; that is gone.
  - `PlainReferences`, `SmartCastReceivers`: the IR of callable references and of smart-cast receivers that the backend reads is the one of 2.4.
  - `for ((val value, val key) in map)` and over `withIndex()` (`ForLoopsLowering`); it was a wrong error message.
  - `IntrinsicConstEvaluation` stays off (P-804). The tripwire of S0-09c is `ConstEvaluationTableTest`; the scan for the annotation is gone, because Kotlin does not read the annotation any more.
- Goldens, new: `value_class_destructuring_by_name`, `value_class_destructuring_by_name_unsupported`, `value_class_read_by_name`, `value_class_typed_equals`, `destructuring_forms`, `destructuring_forms_loops`, `jvm_annotations_no_effect`, `jvm_inline_no_effect`, `jvm_inline_value_class_library`, `smart_cast_receivers`, `tailrec_virtual_unsupported`, `tailrec_warnings`. The outputs come from JVM Kotlin 2.5.0.
- Goldens, changed: 5 `.err` files with Kotlin's own texts or columns. No `.go` file changed. For ADR-0069, 38 files with `@JvmInline` or `@JvmStatic` by habit lost the annotation; 34 cases have other `//line` positions for it, no other Go.
- Deviations: a class with `@JvmInline` has the rules of a bare `value class`, unlike on the JVM (ADR-0069).
- Questions: Q813 updated.
- Verification: on the final sources: `goldenTest` 1206 passed, 0 failed; `goldenProdTest` 1191 passed, 0 failed, 15 skipped (export and library-mode cases have no prod form); unit tests of frontend-bridge, backend, driver and cli 645 run, 0 failed, 2 skipped (goast, 60 tests, unchanged since its run in the spike); `checkStdlib`, `checkStdlibExt`, `leakTest` passed; `e2eTest` 48 passed; `interopTest` 10 passed. Before the change for ADR-0069, the Go of 8 showcase projects and of goktmark was byte-identical to the Go before (`3d-transform` with `[r, h]` in `Teapot.kt`). After it, `gokt-mqqt` was built again: the same Go, 3 new warnings. Not run: `releaseDryRun`, the tests of the showcase projects.
- Findings: `tailrec` is no loop in Go: a depth of 50 million ends in a stack overflow (20 million works), the same on 2.4.21. `xs.withIndex().forEach { (i, x) -> }` of a `List` is refused, the same on 2.4.21.

# P-422 · Follow-ups of P-411 / P-415 / 0.14.1: `String::length`, `kotlin.jvm` default import, `CharSequence.toString()`, doctor stub check (Q1045, Q1047, Q1048, Q1049)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open questions resolved with the sentinel's recommendations, owner 2026-12-20) |
| Depends on | P-411, P-415 |
| Route | scout |
| Spec | docs/dialect.md (Value classes, Strings, stdlib lists); `compiler/frontend-bridge` Session (default imports); launcher doctor |

## Goal
The four rows left open by the last batch are fixed, so Kotlin/JVM sources need no edit for these cases and `gokt doctor` gives no false warning.

## Scope
- in:
  - Q1047 (last part of Q610): `listOf("ab", "c").map(String::length)` compiles and prints `[2, 1]`. Find why the frontend rejects the property reference (`length` declared with `@GoIntrinsic` in `stdlib/src/kotlin/String.kt`; check how other member property references such as `List<*>::size` resolve) and fix it in the stdlib declaration or the reference lowering. Close Q610 and Q1047.
  - Q1048: `kotlin.jvm.*` becomes a default import, as in Kotlin/JVM, in the frontend-bridge session setup (the smallest change, inside `frontend-bridge`); the `kotlin.JvmInline` alias of P-411 in `stdlib/src/kotlin/Annotation.kt` goes. `@JvmStatic`, `@JvmField`, `@JvmOverloads` and `@JvmName` resolve without an import and have no effect (add any that are missing in `stdlib/src/kotlin/jvm/` as no-op annotations, the P-411 pattern).
  - Q1049: `CharSequence.toString()` has a Go mapping (the `String` value itself or `rt.ToString`, whichever the receiver's Go type needs); the CharSequence `replaceFirstChar` overload uses `toString()` again instead of `"" + x`.
  - Q1045: `gokt doctor`'s stub check maps a Go module path to the Kotlin package with the compiler's own mapping (`golang-jwt` is `golang_jwt`), so gokt-realword gets no `stubs stale` warning.
- out: other `kotlin.jvm` APIs (`@Synchronized`, `@Volatile`, `JvmStatic` semantics).

## Solution (sentinel recommendation, owner 2026-12-20)
- Q1048: a real default import (mirrors Kotlin/JVM) beats the alias; the no-op annotations keep JVM sources compiling unchanged.
- Q1049: a direct mapping, no runtime cost for a `String` receiver.
- Q1045: reuse, not re-implement, the compiler's module-path-to-package rule (a shared function or the same table).

## Acceptance criteria
- [ ] golden `stdlib_followups_q1047`: `String::length` in `map`, `@JvmStatic` / `@JvmName` / `@JvmField` / `@JvmOverloads` without import, `kotlin.JvmInline` no longer resolves (a `.err` golden or a frontend unit test), `CharSequence.toString()`; output as Kotlin/JVM
- [ ] `jvm_inline_value_class` and `stdlib_gaps_q610` still pass unchanged
- [ ] launcher unit test for the doctor stub check with a `-` in the module path; `./gradlew launcherCheck` green (regenerate `gokt/` with `launcherSync`)
- [ ] dialect.md and docs-site text proposed; Q610, Q1045, Q1047, Q1048, Q1049 closed
- [ ] Definition of Done (CLAUDE.md) satisfied

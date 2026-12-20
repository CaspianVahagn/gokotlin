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
- [x] golden `stdlib_followups_q1047`: `String::length` in `map`, `@JvmStatic` / `@JvmName` / `@JvmField` / `@JvmOverloads` without import, `kotlin.JvmInline` no longer resolves (a `.err` golden or a frontend unit test), `CharSequence.toString()`; output as Kotlin/JVM
- [x] `jvm_inline_value_class` and `stdlib_gaps_q610` still pass unchanged
- [x] launcher unit test for the doctor stub check with a `-` in the module path; `./gradlew launcherCheck` green (regenerate `gokt/` with `launcherSync`)
- [x] dialect.md and docs-site text proposed; Q610, Q1045, Q1047, Q1048, Q1049 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-20)

- Q1047: `KProperty0/1/2` in `stdlib/src/kotlin/Reflect.kt` extend `() -> V`, `(T) -> V`, `(D, E) -> V` (as in Kotlin), so the frontend accepts `String::length` where a function is expected; the new `PropertyReferenceLowering` (first after `GoPackageQualifierLowering`, before any inliner) turns an unbound `IrPropertyReference` with a getter into the lambda `{ it -> it.<getter>() }` (works for stdlib intrinsic getters, program properties and extension properties; bound references, delegates and `isInitialized` stay as they were). Before this no property reference reached Go at all (`unsupported: PropertyReference`), so `Person::name` works now too.
- Q1048: the frontend session replaces the `FirDefaultImportsProviderHolder` of each session by the Wasm JS provider plus `kotlin.jvm.*` (`Session.kt`, `JvmAwareDefaultImports`; the non-composable `register` overload, the composable one composes with the old provider and loses the import). `LibraryNames.DEFAULT_IMPORTS` has `kotlin.jvm`. `kotlin.JvmInline` alias removed from `Annotation.kt`; no-op `JvmStatic`, `JvmField`, `JvmOverloads`, `JvmName(name)` in `stdlib/src/kotlin/jvm/JvmStatic.kt`. Frontend unit test `JvmDefaultImportTest` (no import resolves, `@kotlin.JvmInline` is unresolved, `@kotlin.jvm.JvmInline` resolves).
- Q1049: `Builtins.classify`: `toString()` of `kotlin.CharSequence` and `kotlin.String` is the `Primitive("kotlin.String", "toString")` mapping (the receiver; `String.toString()` had no mapping either). `replaceFirstChar` CharSequence overload is `transform(..).toString() + ...` again.
- Q1045: `Readiness.kt` `stubbedPackages` / `requestedQualifiers` map the stub path with `stubKotlinNames` (the binder's rule). `ReadinessTest` case with `golang-jwt`. `launcherSync` regenerated `gokt/Readiness.go`.
- Golden `stdlib_followups_q1047` (`String::length`, `Person::name`, `Person::shout` of an extension property, a function-typed local, the four annotations without import, `replaceFirstChar` with a `CharSequence` result); `jvm_inline_value_class` and `stdlib_gaps_q610` pass unchanged. Q610, Q1045, Q1047, Q1048, Q1049 moved to `docs/close_questions.md`; new findings Q1050 (in P-417's report), Q1051.
- Docs: `docs/dialect.md` (callable reference row, `@JvmInline` and `kotlin.jvm` bullet), CHANGELOG `Unreleased / New`. Docs site: proposed text in the scout report, not published.
- Verification: `goldenTest` (all 675) pass; `:compiler:frontend-bridge:test` pass; `launcherSync` + `launcherCheck` pass.

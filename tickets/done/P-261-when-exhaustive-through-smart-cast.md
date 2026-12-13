# P-261 · A `when` that is exhaustive only through an earlier `return` fails: `noWhenBranchMatchedException` intrinsic (GK-104)

| Field | Value |
|---|---|
| Stage / WP | genki findings v0.7.0 (2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend/.../lower/WhenLowering.kt` (`exhaustiveEnum`, `exhaustiveSealed`, Q43, S3-07); ADR-0006 (exception hierarchy); genki `docs/gokotlin-findings.md` GK-104 |

> Verified 2026-12-13: reproduced on v0.7.0-alpha in a scratch project; common idiom (early return, then `when`); no clean build possible either way.

## Goal
A `when` that Kotlin 2.4 accepts as exhaustive through negative smart-cast information (an entry or subtype ruled out by an earlier `return`) compiles to Go.

## Scope
- in: the synthetic `else -> noWhenBranchMatchedException()` that `WhenLowering` leaves when the branches do not name every entry / subtype: lower it to a Go `panic` with a `kotlin.NoWhenBranchMatchedException` value (so `recover` / a Kotlin `catch` sees that class, ADR-0006), as statement and as value; enum, sealed class / interface, `Boolean` and nullable subjects (`null` ruled out earlier).
- out: dropping the branch when the earlier `return` makes it provably dead (data-flow analysis); the redundant-`else` warning of Kotlin.

## Acceptance criteria
- [x] golden `when_exhaustive_smartcast`: the GK-104 example (enum with `if (s == C) return`), a sealed variant, a `when` as value and as statement; the `.out` shows the normal results; Go `gofmt` / `go vet` clean
- [x] a golden or unit test where the panic is caught by a Kotlin `catch (e: NoWhenBranchMatchedException)` (e.g. via an unchecked cast that bypasses the check) if constructible; otherwise say why in the completion note
- [x] the existing exhaustive-`when` goldens unchanged (no new `default:` where the branch is removed today)
- [x] `docs/dialect.md` (when) updated; genki's `// GK-104` workaround in `app/src/main/kotlin/genki/cli/Tui.kt` can go (note it in the completion note, genki is not edited here)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Today: `error: unsupported: intrinsic kotlin.internal.ir.noWhenBranchMatchedException`. With an `else` branch Kotlin warns "'when' is exhaustive so 'else' is redundant", so genki cannot build clean either way. Check whether the stdlib has `NoWhenBranchMatchedException`; add it if not.

## Completion note (2026-12-13)
- **Where:** `WhenLowering` still removes the frontend's synthetic `else -> noWhenBranchMatchedException()` only when the branches name every enum entry / sealed subtype; when the `when` is exhaustive only through what an earlier `return` / `continue` ruled out (an entry, a subtype, `null`), the call survives and `IrToGo.call` now maps the `kotlin.internal.ir.noWhenBranchMatchedException` intrinsic to `panic(rt.NewNoWhenBranchMatchedException(nil, nil))` (`noWhenBranchMatched`, next to `CHECK_NOT_NULL`). In a `switch` / type switch that is its `default:`, at the end of an `if` chain (a subject with a `null` branch) the last statement; a `panic` call is a Go terminating statement, so a `return when` needs nothing more, and a `when` as a value assigns in the other cases only (`var n int; switch s { case ScreenA: n = 10; default: panic(...) }`). Doing it in IrToGo keeps the readable `default: panic(..)` and needed no IR class lookup in a lowering (the stdlib class is not reachable from `GoktContext`).
- **Exception class (ADR-0006):** `kotlin.NoWhenBranchMatchedException` (a `RuntimeException`, Kotlin's four constructors) added to `stdlib/src/kotlin/Exceptions.kt`, `rt/throwable.go` (`NoWhenBranchMatchedException` / `...Base` / `New...` / `New...Cause`, test `TestNoWhenBranchMatchedException`) and `TypeMapper.EXCEPTIONS`, so `catch (e: NoWhenBranchMatchedException)` is `case rt.NoWhenBranchMatchedException:`. `rt.Unreachable()` (rt/when.go) was not reused: it panics with a *string*, which a `catch` sees as `RuntimeException: NoWhenBranchMatchedException`, not the class; its uses are the defaults Go needs at places Kotlin knows to be dead (Q149, P-256). Left as it is, recorded as Q670.
- **Boolean:** Kotlin 2.4 does not count a `Boolean` value ruled out by an earlier `return` (`if (b) return; when (b) { false -> .. }` is "'when' expression must be exhaustive. Add the 'true' branch"), so there is no smart-cast Boolean case. A `when (b) { true -> ..; false -> .. }` without `else` used to fail with the same unsupported intrinsic (no golden had one); `exhaustiveEnum` now treats `true` / `false` as the entries of a `Boolean` subject, so its synthetic `else` is dropped like an enum's (no dead `default:`), golden functions `YesNo` / `Flag`. A nullable `Boolean?` subject is an `if` chain (not a switch) and keeps the panicking `else`.
- **Catch test:** the `default` is reachable only through a value that an unchecked cast let in: `(Holder<Shape?>(null) as Any) as Holder<Shape>` gives a null `Shape`; `area(ghost)` (a private function: the JVM null-checks parameters of non-private ones) panics with the exception, caught by `catch (e: NoWhenBranchMatchedException)` (message `null`), and the statement form (`handle(nobody)`) by `catch (e: RuntimeException)` with `e is NoWhenBranchMatchedException`. This matches Kotlin/JVM, where both `is` tests fail on null and the `else` throws.
- **Golden `when_exhaustive_smartcast`:** the GK-104 example (`return when`), a statement `when`, a stored value and an argument, a nullable subject (null ruled out; null and an entry ruled out), a `null ->` branch (`if` chain), `continue` in a loop with the value an operand of `+=`, a sealed interface with an `object` subtype ruled out by `is`, a sealed class as a statement with two subtypes ruled out, a lambda, `Boolean`, and the catches. `.out` written from Kotlin semantics (no kotlinc on the machine), run output identical.
- **genki:** the `// GK-104` workaround in `app/src/main/kotlin/genki/cli/Tui.kt` can go (genki not edited here).
- Existing goldens unchanged (run without `-PupdateGolden`): `when_basic`, `when_subjectless`, `expr_when`, `enums`, `enums_unsupported`, `enum_entries_print`, `enum_entry_bodies`, `enum_entry_state`, `enum_init`, `sealed`, `sealed_missing`, `sealed_open`, `nested_sealed`, `generics_sealed`, `generics_open`, `data_object_sealed`, `nothing_when_branch`, `readable_val_if_when`, `type_switch_nullable_branch`, `export_types`, `try_finally_infinite_loop`, `select_all_cases_return`, `try_catch`.
- Deviations: none from the ticket; the brief's Boolean-with-a-ruled-out-value case is impossible in Kotlin 2.4 (above). No ADR (ADR-0006 hierarchy extended by one stdlib class, as for `UninitializedPropertyAccessException`).
- Docs: `docs/dialect.md` (`when` S1-03, sealed S3-07, the exception list). Docs site (`../gokotlinDocs`, not edited here): `guide/control-flow.mdx` (line "An exhaustive `when` over a sealed type or enum needs no `else`"), `guide/sealed-and-enums.mdx` (synthetic `else` paragraph), `guide/exceptions.mdx` (class list), `reference/agents.mdx` (one bullet), then `pnpm run publish`.
- Findings added: Q670 (`rt.Unreachable()` panics with a string).
- Verification (2026-12-13, targeted):
  - `./gradlew goldenTest -Pcase=when_exhaustive_smartcast` PASS (gofmt / vet clean, stdout matches)
  - `./gradlew goldenTest -Pcase=<each existing case above>` PASS
  - `./gradlew :stdlib:checkStdlib` PASS
  - `(cd rt && go vet ./... && go test ./...)` PASS

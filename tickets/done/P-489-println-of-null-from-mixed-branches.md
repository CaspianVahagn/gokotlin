# P-489 · `println` of a null value whose static type is a mix prints `<nil>`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`println(x)` of a null value prints `null` whatever the static type of `x` is.

## Evidence (reproduced with 0.19.0-alpha, found by P-487)
**Silently wrong.** `fun main() { val a: Int? = null; val b: String? = null; val n = 1; println(if (n == 1) a else b) }` prints `<nil>`, Kotlin prints `null`: the type of the `if` / `when` is
`Comparable<*>?`, a Go `any`, and the argument goes to `fmt.Println` as it is. A string template of the same value (`"$v"`) is right, `println` of an `Any?` too.

## Scope
- in: `print` / `println` of an `if` / `when` / `?:` with branches of different types, of a local of such a type, of a `Comparable<*>?`
- out: other uses of `Comparable<*>`

## Acceptance criteria
- [x] goldens with the output of JVM Kotlin, null and non-null, for `print` and `println`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. `print` / `println` give every value whose Go type is `any` to `rt.ToString` (`argFor` in `IrToGo.kt` uses `isGoAny`, as the string template did), so `Comparable<*>(?)`, the type of an `if` / `when` / `?:` with different branch types, prints `null`; a non-null `Comparable<*>` holding `5.0` prints `5.0` (it printed `5`). The nullable stdlib types that are a Go channel, pointer or interface of rt (`Iterator?`, `Sequence?`, `Result?`, `Comparator?`, `AutoCloseable?`, `ByteBuilder?`, `Chan?`) printed `<nil>` too and now take `rt.ToString` (`TypeMapper.isStdlibReference`). Non-null concrete types keep the plain `fmt.Println`. Golden `println_null_mixed` (output of JVM Kotlin 2.4.21). No existing golden changed. Open: a nil channel given to `Any` / `Any?` / `T` is not null (not in this ticket).

Verification: `goldenTest` 796 passed, `:compiler:backend:test`, `:cli:test`, `launcherCheck`, `-p gradle-plugin check`, all green.

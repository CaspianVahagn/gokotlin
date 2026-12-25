# P-494 · `assertNull` of a nullable `Chan`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`assertNull(x)` compiles for every nullable type, a `Chan<T>?` included.

## Evidence (NG-022, unchanged in 0.19.0-alpha)
`fun gate(): Chan<Unit>? = null`, then `assertNull(gate())` in a test: `error: unsupported: nullable value kotlin.Chan? in a string template (a nullable reference needs toString, S3-12)`. The template is the failure message of `stdlib/src/kotlin/test/Assertions.kt:101`, not the user's code. Function types work since 0.19.0-alpha.

## Scope
- in: `Chan`, `SendChan`, `ReceiveChan` and any other type that still fails in `assertNull`, `assertEquals`, `assertNotNull`, `assertSame`: go through the kinds of types and list them in the Completion note
- in: `"$chan"` of a nullable channel in user code: the same text as for a non-null one, or `null`

## Acceptance criteria
- [x] Golden (test source set) with passing and failing assertions
- [x] No Go reflection added
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. Templates, `println`, `== null`, `==` and `===` handle the stdlib's reference types (`TypeMapper.isStdlibReference`, `IrToGo.stdlibEquality` / `stdlibText`); golden `test_assert_reference_kinds` (test source set, passing and failing assertions). No reflection added to generated code or rt.

Kinds checked with `assertNull`, `assertEquals`, `assertNotNull`, `assertSame` (nullable and not):
- fixed: `Chan`, `SendChan`, `RecvChan`, `Iterator`, `Sequence`, `Result`, `Comparator`, `AutoCloseable`, `ByteBuilder`, `Job`, `Deferred`, `Flow`, `Comparable<*>` (`assertEquals`);
- worked already: `Pair`, user class, interface, enum, value class (not `assertSame`), primitives and `String` (not `assertSame`), `Any`, `Number`, `UInt`, collections (`assertNull` / `assertEquals`), nullable arrays (`assertNull`), `Throwable` (not `assertSame`);
- still reported with a position: `assertEquals` / `assertSame` of two function values (P-461: Go has no `==` of funcs; `assertNull` works); `===` of value types, collections, `Any`, `Comparable<*>`, `Number` (as before, by design) and of `Throwable`; `assertEquals` of two arrays (`==`, and the text of a non-null array); the types without a nullable Go form (`Unit?`, `StringBuilder?`, `Mutex?`, `Lazy?`).
`ReceiveChan` of the ticket is `RecvChan`.

Verification: `goldenTest` 796 passed, `:compiler:backend:test`, `:cli:test`, `launcherCheck`, `-p gradle-plugin check`, all green.

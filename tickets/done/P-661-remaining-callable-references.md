# P-661 · Callable references that are still a diagnostic

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | P-644 |
| Route | major |
| Spec | docs/dialect.md, table of function values |

## Goal
The references of Kotlin that have no Go method value are the func literal that a hand-written lambda is.

## Evidence
Found by P-644, golden `callable_reference_unsupported`. Reported today, each with its position:
- an extension with a bound receiver, `v::scaled`;
- a member of a companion object, `V::of`, `V.Companion::of`;
- a constructor, `::V`;
- a function of the standard library that is not one Go function: `xs.forEach(::println)`, `::sqrt` of `Float`, `String::uppercase`;
- a top-level property, `::limit` (the message is only `unsupported: PropertyReference`);
- a member with type parameters, `v::tag`.

## Scope
- in: these forms as a lambda in the IR (`BoundReferenceLowering` does it for a bound property and for an adapted reference: the receiver once, the rest per call); a function that is one Go function stays that function
- out: `get`, `set` and `name` of a property reference; references to suspend functions (P-27)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`; `callable_reference_unsupported` keeps only what stays reported
- [x] A comparison with such a reference is still reported (P-461)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-26.

`BoundReferenceLowering` turns every reference that has no Go function or method value into the lambda it stands for: bound extensions, constructors, members with type parameters, functions of the standard library and of Go packages, `@Throws` functions of another package, members that are a Go method with several results, top-level properties. The bound receiver is evaluated once. A member of a companion object loses its receiver and is the Go function of the package, so two references to it are one function value: `contains`, `indexOf` and `==` of an `Any` find them equal; `==` written between two function values is refused, as before (P-461).

- The parameters of the lambda have the types that the place asks for: `listOf(1).forEach(::println)` is `{ p0: Int -> println(p0) }`, `sortedWith(::compareValues)` compares two `Int`.
- Also fixed: a captured receiver whose name is one of the lambda's parameters (`p0`) goes to a temporary; `Comparator<Int>(f)` of an `f: (Any?, Any?) -> Int` was Go that does not compile.
- Still reported: a comparison with such a reference (P-461), a reference to a suspend function (P-27), a generic function whose `T` is a `Unit` result (ADR-0003). `get`, `set` and `name` of a property reference are out of scope.
- Goldens: `callable_reference_lambda`, `callable_reference_lambda_places`, `callable_reference_lambda_members`, `callable_reference_packages` (output of JVM Kotlin), `go_function_reference` and `go_multi_override_reference` (was `go_multi_override_unsupported`; both written by hand), `callable_reference_unsupported` rewritten.
- Changed: `HeaderLibraryRoundTripTest` (a reference to a companion function is that function, also against a library header; it was refused), `string_format_rejected` (`"%s"::format` compiles now, the case uses a format that is no constant).

Verification: 450 goldens normal and 172 with `--prod` (every case with a reference, a range, `Unit` or a diagnostic), unit tests of backend, driver and frontend-bridge, `checkStdlib`, `launcherSync` without a change, `go vet` and `go test` of `rt`. The full `goldenTest` is the batch gate.

**Review, 2026-12-26** (with P-650): a reference to a member of an `object` or companion with an initialiser that runs code initialises it where the reference is, as on the JVM (was at the first call). An adapted reference without a receiver (`xs.map(::U)` with default values) is the lambda, which an inline function takes in: `append(result, NewU(p0, 3))` (was a func variable in front of the loop). Golden `callable_reference_defaults` (output of JVM Kotlin).

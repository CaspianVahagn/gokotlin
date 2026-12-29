# P-801 · A context parameter ends in an internal error instead of a diagnostic

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | scout |
| Spec | docs/dialect.md (context parameters) |

## Goal
`context(l: Log) fun work()` is reported as unsupported at its line, as `docs/dialect.md` says, or it works.

## Scope
- in: `class Log { fun add(s: String) = println(s) }`, `context(l: Log) fun work() { l.add("x") }`, `with(Log()) { work() }` gives `internal error: ... undefined: l` (0.21.0-alpha and 2.5.0 alike)
- in: functions, properties, members, function types with a context; a lambda of such a type
- out: support, unless it turns out to be the smaller change: a context parameter is an ordinary first parameter in Go. Say so in the note, the owner decides

## Deliverables
- diagnostic at `.kt:line:col` with a way out (pass it as a parameter), golden of the diagnostics

## Acceptance criteria
- [x] No form of a context parameter reaches an internal error
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).

## Completion note

- Date: 2026-12-29
- Summary: `ContextParameters` (frontend-bridge) reports every `context(...)` of the user's files once, at the word `context`, with the declaration or type to write instead (`CONTEXT_PARAMETERS_NOT_SUPPORTED`). It walks the syntax tree of each file after Kotlin's checkers: on functions, members, overrides, local and anonymous functions, properties, classes, constructors, and function types wherever they are written. It is no checker, because `@Suppress` turns off every error of a checker.
  - Kotlin's errors that such a declaration causes are dropped (`NO_CONTEXT_ARGUMENT`, `CALLABLE_REFERENCE_TO_CONTEXTUAL_DECLARATION`, which recommends an `-X` flag, and others: `ABOUT_CONTEXT`), also the unresolved uses of a failed reference (`val f = ::work; f()`, `DestructuringCascade`).
  - `contextOf<T>()` and `context(value) { }`, which the stdlib does not have, get a hint (`ImportDiagnostics`).
  - A library with a context parameter does not compile (its file and line are named), so no program meets one in a header.
- Breaking: an `inline` function with a context parameter, and one that never reads it, compiled by accident; in CHANGELOG.
- Deviations: none.
- Size of support, for the owner: small. A spike (a pass of 13 lines, first in `Phases.kt`, that makes a `Context` parameter a `Regular` one, plus `contextOf` and `context` with one value in the stdlib) printed what JVM Kotlin prints for 34 of 35 probes (the other one was refused for an `is Function<*>`): members, overrides, interfaces, delegation, operators, properties, function types, generics, overloads and, for the largest one, `--prod`. A `path:` library and `suspend` functions ran too, without a comparison. fir2ir puts the context first in the parameters and arguments, so calls need no change. What is left is in the report of the ticket.
- Goldens: `context_parameters_unsupported`, `context_parameter_types_unsupported`, `context_parameters_way_out` (output from JVM Kotlin 2.5.0). Unit test: `ContextParametersTest`.
- Verification: `goldenTest` 1209 passed, 0 failed; `goldenProdTest` for `context_parameters_way_out` passed; `:compiler:frontend-bridge:test` 92 run, 0 failed; `:compiler:driver:test` 344 run, 0 failed, 2 skipped. No existing golden changed. Not run: the full `goldenProdTest`, `e2eTest`, the sample projects (none uses a context parameter), the docs site.

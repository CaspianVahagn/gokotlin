# P-230 · A default argument that names a private declaration of another package is Go that does not compile (found in the P-198 spike)

| Field | Value |
|---|---|
| Stage / WP | found in the P-198 spike (docs/research/2026-12-p198-header-spike.md, "Noticed") |
| Depends on | — |
| Route | major |
| Spec | `DefaultArgsLowering` (defaults copied to the call site, no `$default` function), plan §3.2 naming, ADR-0045 (libraries under A) |

## Goal
`package lib; private val defaultGreeting = "hello"; private fun suffix() = "!"; fun greet(name: String, greeting: String = defaultGreeting + suffix())`, called as `greet("world")` from `package app`, builds and prints `hello!`-based output, as in Kotlin.

## Scope
- in: today `gokt build` succeeds and `go build ./gen/...` fails with `undefined: lib.defaultGreeting` / `undefined: lib.suffix`: the default expression is copied to the call site in another Go package and reads unexported names. Choose a fix (e.g. when a default names a declaration not visible at the call site, generate an exported default helper in the callee's package, `GreetDefaultGreeting()`, and call it; or export such declarations under a mangled name) and record it in docs/dialect.md. Also a library under ADR-0045 A, `internal` declarations, and a default that names a private member of the callee's class.
- out: header linking (P-198).

## Acceptance criteria
- [ ] the form above (multi-package golden) compiles and prints Kotlin's result; a same-package call keeps today's inlined default (no `.go` change for existing goldens unless justified)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Kotlin evaluates the default in the callee's scope; evaluation order of arguments and defaults stays Kotlin's (P-41 era rules in docs/dialect.md).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result

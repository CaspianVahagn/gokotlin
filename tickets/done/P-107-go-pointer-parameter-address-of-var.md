# P-107 · A Go `*T` parameter that receives a Kotlin `var` gets its address, not a copy (`huh.Input.Value(&name)`)

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 huh spike (Q457); blocks P-102a |
| Depends on | S5-07 |
| Route | scout |
| Spec | ADR-0009, docs/dialect.md (Calling Go) |

## Goal
`newInput().value(name)` writes what the user typed into `name`; today it writes into a copy and the program silently reads the old value.

## Scope
- in: a stub parameter `*T` (bound as `T?`, `rt.Ptr(x)`) whose argument is a local `var`, a property or a field is passed as `&x` (the variable escapes, as in Go); for a `val` or an expression the copy stays or is an error; decide the Kotlin spelling (plain argument if unambiguous, else an explicit marker) in an ADR note; golden with a local Go module whose function writes through a `*string`, `*bool`, `*int`, a struct field
- out: `Accessor[T]` (P-108)

## Acceptance criteria
- [x] golden + run: `read(&x)` through a Go function changes the Kotlin `var`; a `val` argument is a diagnostic
- [x] the P-102 spike's `huh/` program works without the `Value(&name)` patch in `huh-build.sh`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q457 has the evidence. The copy is silent: nothing fails, the value is just unchanged. Spike scratch: `${CLAUDE_JOB_DIR}/tmp/p102-spike/huh`.

## Completion note
- Date: 2026-12-07
- Summary: `GoCalls.arguments` passes a non-null `var` (local, `var` property of a class of the program, `var` field of a Go struct) to a Go `*T` parameter (`String?`, `Int?`, `Boolean?`) as `&x` / `&recv.Field` (`pointerArgument`); a non-null `val`, a parameter or a `val` property is a diagnostic (`which may write through it`); a constant or any other expression stays `rt.Ptr(v)`; a nullable argument is the box itself as before. No new Kotlin spelling. Goldens `go_address_of_var` (run: `flag.StringVar/IntVar/BoolVar` change a local var, a property, a captured var; `rt.Ptr(0)` for a constant) and `go_address_of_val` (diagnostics). The huh spike builds without the `Value(&x)` sed patch and round-trips the typed value (`xtrue` on the pty).
- Deviations from ticket/spec (+ ADR link): none; the golden uses `flag` of the standard library, because golden cases cannot import a local Go module. The struct-field case is in the code (`pointerArgument` of a Go stub `var`) and not in a golden. ADR-0009 amendment (P-107, P-108).
- Findings / open questions added to docs/open-questions.md: none new; Q457 resolved.
- Verification: `./gradlew goldenTest -Pcase=go_address_of_var` and `-Pcase=go_address_of_val` pass; `./gradlew goldenTest` 317 passed; `./gradlew check`; huh spike built with `gokt-jvm build`, `go vet`, run on the pty.

# P-38 · Export 2: default parameters and `@GoOverloads`

| Field | Value |
|---|---|
| Stage / WP | S6.3 (plan) |
| Depends on | P-37, ADR-0030 decision #9 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (decision #9), plan S6.3, docs/dialect.md (defaults) |

## Goal
A Kotlin function with default parameters exports only its full signature, unless `@GoOverloads` asks for variants that a Go consumer can call without the defaults.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 9 | Default parameters in Go | A `@GoOverloads` generates arity-suffixed variants (`ParseUser1`); B options pattern; C full signature only | A |

If the owner picks C, close this ticket as "not needed" (the full-signature behaviour is tested by `export_defaults` of P-37's harness); if B, the ticket is rewritten before it starts.

## Scope
- in: `gokotlin.GoOverloads` annotation (functions, member functions, constructors); variants for every trailing-default prefix; variant bodies call the full function with the defaults evaluated like the call-site fill-in (S3-01, evaluation order and side effects of default expressions as in Kotlin); names checked by P-37's clash rule; `@GoName` on the function names the full one, variants derive from it; unannotated function: no variants, a diagnostic is not needed.
- out: options struct (`@GoOptions`, later); defaults of interface / override methods (P-09 follow-ups).

## Deliverables
- `stdlib/src/gokotlin/GoOverloads.kt` (new), lowering / codegen in `compiler/backend/...`.
- `tests/golden/export_defaults` (positive, with `.go`, `.out`), `tests/golden/export_defaults_clash` (negative: variant name taken), `tests/interop/export_defaults` (Go test calls the full function and each variant).
- `docs/dialect.md`: "Export to Go" chapter, defaults.

## Acceptance criteria
- [ ] The Go test of `export_defaults` calls `ParseUser(s, true)`, `ParseUser1(s)`; results equal the Kotlin calls.
- [ ] A default expression that has a side effect runs once per call, in order, in a variant as in Kotlin (golden `.out`).
- [ ] Without `@GoOverloads` the generated Go has no variant (golden `.go`).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Variants are exported only when the function is exported; a private function with `@GoOverloads` is a warning.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

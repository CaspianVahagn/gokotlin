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
- [x] The Go test of `export_defaults` calls `ParseUser(s, true)`, `ParseUser1(s)`; results equal the Kotlin calls.
- [x] A default expression that has a side effect runs once per call, in order, in a variant as in Kotlin (golden `.out`).
- [x] Without `@GoOverloads` the generated Go has no variant (golden `.go`).
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Variants are exported only when the function is exported; a private function with `@GoOverloads` is a warning.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-04
- Summary: `stdlib/src/gokotlin/GoOverloads.kt` (`@GoOverloads`, targets FUNCTION and CONSTRUCTOR). `GoOverloadsLowering` (new, `lower/`, before `DefaultArgsLowering` in `Phases`) adds, right after an annotated public function, one IR function per trailing-default prefix (origin `GoktOrigins.GO_OVERLOAD`), named `<name><Go parameter count>` (`parseUser1`; the receiver of a method does not count, an extension receiver does) with the visibility of the function, whose body calls the function with empty argument slots; `DefaultArgsLowering` then fills them, so a variant evaluates the defaults exactly like a call (order, once per call, temporaries, parameters read by later defaults). The variant copies `@Throws` (it has the wrapper) and `@GoName` with the count appended (`@GoName("Render")` gives `Render2`, `Render1`). The names go through `GoNaming` as ordinary declarations: a clash is the P-37 error in export mode (`describe` calls the variant "the variant that @GoOverloads makes"). Without the annotation nothing is added (`Scale` in the golden). Works on top-level functions, extensions and methods of final classes.
- Diagnostics: errors for a member of an interface, open / abstract class, an override, an object / companion / enum / value class member, a generic, `suspend` or `inline` function and a constructor; warnings (no effect) for a private or internal function and for a function without a default parameter at the end.
- Deviations from ticket/spec: constructors are an error for now and moved to P-81 (the variant would be a secondary constructor delegating to `IrDelegatingConstructorCall`, which `DefaultArgsLowering` does not visit, and constructors are named arity-first); private functions with `@GoOverloads` are a warning as the ticket says, and so are internal ones (Q408). The variants are Go-only: the frontend does not know them, so the golden `.out` shows the effects of the Kotlin calls and the interop test proves the variants (Go calls them and reads the effect log). No ADR change.
- Findings / open questions added to docs/open-questions.md: Q408; follow-up ticket P-81.
- Tests: goldens `export_defaults` (`.export`, positive: full function, `@GoName`, extension, method, `@Throws`, effectful defaults in `.out`, an unannotated function without variants), `export_defaults_clash` (`.export`, negative), `export_defaults_unsupported` (errors and warnings); interop `export_defaults` (Go calls `ParseUser`, `ParseUser1`, `Configure` .. `Configure3`, `String_shout1/2`, `Counter.Add0/Add1`, `Divide1`; the log of the defaults proves once per call, in order, only the omitted ones; Kotlin's own call fills the same).
- Docs: `docs/dialect.md` (Export to Go: Default parameters), `stdlib/src/gokotlin/GoOverloads.kt`.
- Verification (2026-12-04): see P-39 (same runs).

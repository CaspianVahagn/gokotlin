# P-81 · `@GoOverloads` on constructors

| Field | Value |
|---|---|
| Stage / WP | S6.3 (plan) |
| Depends on | P-38 |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (decision #9), tickets/done/P-38-export-default-arguments.md, plan S6.3 |

## Goal
A class whose constructor has default parameters (`class Config(val name: String, val port: Int = 80)`) gets the Go constructors `NewConfig1(name)` on request, like a function gets its variants.

## Scope
- in: `@GoOverloads` on a primary or secondary constructor (the annotation already allows the target; P-38 reports it as "not supported yet"): one variant per trailing-default prefix, named `New<Class>` + the number of parameters (`NewConfig1`), built as a secondary constructor that delegates to the annotated one without the omitted arguments; the defaults are filled like those of a call (`DefaultArgsLowering` does not visit `IrDelegatingConstructorCall` today, check what a secondary `constructor(x: Int) : this(x)` does with defaults); `@GoName` on the constructor names the full one and the variants derive from it (`@GoName("NewCfg")`, `NewCfg1`); the clash rule of P-37 applies (constructors of one class are numbered `NewConfig_1`, `NewConfig_2` by parameter count today, `GoNaming` keys them as overloads).
- out: constructors of open / abstract classes, enums and value classes; `@GoOptions`.

## Deliverables
- `GoOverloadsLowering` (constructor case instead of the error), a golden `export_defaults_constructors` (`.export`) and a case in `tests/interop/export_defaults`, `docs/dialect.md` (Export to Go, defaults).

## Acceptance criteria
- [ ] The Go test calls `core.NewConfig(name, port)` and `core.NewConfig1(name)`; the results equal the Kotlin construction with defaults, and an effectful default runs once per call.
- [ ] Without `@GoOverloads` the Go code has only the full constructor.
- [ ] The unsupported-constructor line of `export_defaults_unsupported.err` goes away or changes to the remaining cases.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found by P-38: the naming of constructors is arity-first (`arityFirst` in `GoNaming`), so a variant constructor that is only another overload would be named `NewConfig_1` unless it carries an explicit `@GoName`; copy the annotation the way the function variants do.

## Completion note
- Date: 2026-12-04
- Summary: `GoOverloadsLowering.constructorVariants`: one secondary constructor (origin `GO_OVERLOAD`) per trailing-default prefix, delegating to the annotated constructor with empty argument slots. `DefaultArgsLowering` now visits `IrDelegatingConstructorCall`, so the defaults are filled like a call's. `GoNames` names a variant `<Go name of the full constructor><parameter count>` explicitly (`NewConfig1`; `NewSrv1` for `@GoName("NewSrv")`), so arity-first numbering does not apply to it. `ClassCodegen` accepts the temporaries of the defaults in front of the delegating call (`delegationHead`, both constructor shapes). Errors for constructors of open / abstract, generic, enum, inner, object and value classes; warnings for a non-public constructor and one without a trailing default. Goldens `export_defaults_constructors` (`.export`; `.out` shows the effect order), `export_defaults_unsupported` updated (constructor cases); interop `export_defaults` gains `Config` / `Server` and `TestConstructorVariants` (Go calls `NewConfig`, `NewConfig2`, `NewConfig1`, `NewSrv`, `NewSrv1`; the effect log proves once per call). `docs/dialect.md`, `stdlib/src/gokotlin/GoOverloads.kt` doc.
- Deviations from ticket/spec (+ ADR link): none. A secondary annotated constructor next to the primary still clashes by the P-37 rule (`@GoName` on one of them; the golden does it). The variant bodies read `c := NewConfig(...); return c` like every secondary constructor (existing shape).
- Findings / open questions added to docs/open-questions.md: none
- Verification: see the end of the P-80 completion note (same runs).

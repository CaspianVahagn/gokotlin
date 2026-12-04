# P-46 · Open classes and Kotlin interfaces implementing Go interfaces (split from P-26, Q164)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC |
| Depends on | P-19 (done) |
| Route | research → scout |
| Spec | docs/open-questions.md Q164; docs/adr/0025 item 5, ADR-0009; golden `go_iface_writer`, `go_iface_object`, `go_iface_inherited` (diag), `go_iface_missing` (diag) |

## Goal
A Kotlin `open class` can implement a Go interface (`io.Writer`) and subclasses inherit the implementation; a Kotlin `interface` can extend a Go interface and its implementers satisfy it.

## State today
Only a final, non-generic class (and an `object`) implements a Go interface: the wrapper methods (`Write` calling the Kotlin method and converting `error`) live on the class struct. An open class is generated as `XBase` plus a dispatch through `self`; its wrapper cannot take the Go name `Write` (taken by the Kotlin method itself, Q164 last sentence), so open classes, Kotlin interfaces that extend a Go one, and a member that overrides a Kotlin member and a Go method at once are diagnostics.

## Scope
- in: wrappers on the `Base` struct with the interface assertion on the interface type; a Kotlin interface that extends a Go interface (implementers get the methods; the assertion is generated per implementer); a member that overrides both (name resolution rule, decision 1)
- in: goldens `go_iface_open` (open class as an `io.Writer`, a subclass overriding `write`), `go_iface_kotlin_extends`, diagnostics kept for what stays unsupported (generic Go interface, two Go interfaces with clashing methods)
- out: generic Go interfaces (P-26); P-26/P-47 items

## Acceptance criteria
- [x] a subclass of an open class that is an `io.Writer` is passed to `fmt.Fprintf` and its override is the one that runs (golden stdout proves dynamic dispatch)
- [x] the assertion `var _ io.Writer = (*X)(nil)` compiles for the open class, its subclass and the Kotlin-interface implementer
- [x] `go_iface_inherited` and `go_unsupported`-style expectations updated; Q164 dispositioned; dialect.md line 1538 updated
- [x] ADR-0033 (extends 0025) if decision 1 is not the default below; Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = (a) the Kotlin member is the Go method, a converting wrapper only where types differ. #2 = (a) the wrapper lives on `XBase`.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Go method name when a Kotlin member and a Go interface method coincide (`write` vs `Write`; D22: exported = capitalised) | (a) the Kotlin member is the Go method (`Write`) when it overrides the Go interface method, a wrapper only when types need converting (`error` result, `[]byte`); (b) always a separate wrapper `Write` and the Kotlin member is renamed (`write_`) | (a): readable output (DoD 3), one method; the converting wrapper is needed for `error` results anyway, so (b) would be the exception only where signatures match exactly |
| 2 | Where the converting wrapper lives for open classes | (a) on `XBase` (inherited by embedding, calls through `self`); (b) generated again per subclass | (a): Go embedding gives subclasses the method, and `self` dispatch is how the open-class lowering already works; (b) duplicates code per subclass |

## Completion note (2026-12-04)

An open class implements a Go interface: the converting wrapper (`Write`) is a method of `XBase` and calls the Kotlin member through `self`, so a subclass override is what Go runs (golden `go_iface_open`: `Upper : Sink` passed to `fmt.Fprintf`, stdout proves the override). A Kotlin interface that names a Go interface is a Go interface that embeds it; implementers declare the member and get wrapper and assertion (`go_iface_kotlin_extends`). The open class's Go interface type also embeds the Go interface, so `Sink` values are `io.Writer`s. `var _ io.Writer = (*T)(nil)` is written for the open class (not abstract), each subclass and each implementer (`GoImplements.reachable`).

Owner decisions 1 (a) and 2 (a) are the defaults: no new ADR, amendment in ADR-0025 (item 5). Decision 1 needed no new rule: a member that needs a wrapper is already the unexported Kotlin method (`write`) and the wrapper takes the exported Go name (D22 case split), a member with the Go signature is the Go method.

Deviations: (1) a member that inherits from a Kotlin superclass that does not implement the Go method (`go_iface_inherited`, Q165) stays reported, as does a member that overrides a Kotlin member and a wrapped Go method (new diagnostic): the supertype member has the exported Go name `Write` with another signature, and `*Sink` could not be a `Base`. Both are in `go_iface_open_unsupported` (+ `go_iface_inherited`). (2) New diagnostic for two Go interfaces whose same-named methods differ in the signature (reported alone). (3) An abstract member that implements a Go method has no wrapper; the overriding subclass gets it. A generic class stays reported.

Q164 dispositioned in `docs/open-questions.md`; dialect.md "Kotlin classes that implement Go interfaces" and the Calling Go "Not yet" bullet updated.

Verification: `./gradlew goldenTest -Pcase=go_iface_open|go_iface_kotlin_extends|go_iface_open_unsupported|go_iface_inherited|go_iface_writer|go_iface_object` green; `./gradlew check` see the scout report.

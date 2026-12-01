# S3-05 · Interfaces + default methods

| Field | Value |
|---|---|
| Stage / WP | S3.5 (plan) |
| Depends on | S3-01 |
| Route | scout |
| Spec | docs/spec/04-type-system.md#type-mapping-decision |

## Goal
Map Kotlin interfaces to Go interfaces, with default methods as package funcs and forwarding methods on implementers.

## Scope
- in: `interface` with abstract + default methods, abstract/default properties (as `X()` getter methods), classes implementing several interfaces, interface values as Go interface values (nil = null), interface extending interfaces (Go embedding), `fun interface` SAM -> func-typed or interface per S1-07 rules.
- in: default method `Greeter.hello()` -> `func Greeter_hello(self Greeter) string` (unexported) and a forwarding method on each implementing class that does not override it.
- out: class inheritance, `super<I>.f()` (S3-06); delegation `by` (S3-16); sealed (S3-07); generic interfaces (S3-13).
- out: export concerns (S6).

## Deliverables
- `tests/golden/interfaces.kt` + `.out` + `.go` (new) – abstract + default method, diamond of two interfaces, override of default, interface-typed collection
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/InterfaceLowering.kt` (new) – default-method extraction, forwarding-method synthesis
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/InterfaceCodegen.kt` (new)
- `docs/dialect.md` – "Interfaces"

## Acceptance criteria
- [x] `interface Shape { fun area(): Double; fun describe() = "area=${area()}" }` emits `type Shape interface { Area() float64; Describe() string }`
- [x] class implementing only `area` gets generated `Describe()` forwarding to the default func, which calls `self.Area()` (virtual)
- [x] class overriding the default keeps its own body, no forwarding generated
- [x] diamond (two interfaces with same default) requires explicit override (Kotlin frontend error) and `super<A>.f()` is reported as unsupported until S3-06
- [x] `List<Shape>` iteration dispatches dynamically; interface-typed `null` is Go `nil`
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Decision to record in S3-06's ADR-0002: the `_vt` virtual interface naming is shared with this ticket; keep interface method sets exported/unexported per D22.
- Pitfall: nil interface vs typed-nil pointer. `var s Shape = (*Circle)(nil)` is non-nil; never assign a nullable class ref (`*Circle`) into an interface without a nil check helper (`rt.IfaceOrNil` or emitted `if p != nil`).
- Interface properties: getter method only; `var` adds `SetX`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: interfaces are Go interfaces (own members plus embedded superinterfaces; `TypeMapper` maps interface types, nullable or not, to the interface value). Instead of the `lower/InterfaceLowering.kt` + `codegen/InterfaceCodegen.kt` pair of the ticket, the work sits in `ClassCodegen` (`declareInterface`, `forwarder`, `accessor`) and `GoNaming`, because no IR rewrite was needed: a default body is a package function `shape_describe(self Shape, ...)` emitted from the original IR (`<this>` prints as `self`), and the fake overrides fir2ir already puts into every implementing class are the forwarding methods (`Circle.describe` calls `shape_describe(c)`). `GoNaming` names interfaces before their implementers and gives an overriding member the Go name of what it overrides (`Entry.fixed`), so method sets match; a property that is part of a method set (interface member, override, custom accessor) keeps its field as `x_` and its default accessors become real methods. Nullable class reference -> interface goes through `rt.IfaceOrNil[I](p)` (new in `rt/iface.go` + table test) in `exprAs`; `var g Greeter = b` keeps the declared type, untyped `nil` is not a "typed" initializer. `super<A>.f()` and SAM conversion are diagnostics. Goldens: `interfaces`, `interfaces_props`, `interfaces_unsupported` (.err). `docs/dialect.md` "Interfaces (S3-05)".
- Deviations from ticket/spec (+ ADR link): no separate `InterfaceLowering` / `InterfaceCodegen` files (see summary; the forwarders come from fir2ir's fake overrides, the synthesis is codegen); default function naming is `<interface>_<method>` unexported (`shape_describe`), as the ticket's "(unexported)" says, not the exported-looking `Greeter_hello` of its example. No ADR: ADR-0002 (S3-06) inherits these names.
- Findings / open questions added to docs/open-questions.md: Q87 (SAM conversion), Q88 (slice covariance, nil-check coverage)
- Verification: `./gradlew build` and `./gradlew check` green (golden all PASS), `(cd rt && go vet ./... && go test ./...)` ok.

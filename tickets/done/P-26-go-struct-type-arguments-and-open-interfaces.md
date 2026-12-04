# P-26 · Struct type arguments and type-set constraints of Go generics, `fResult` on interfaces (from P-19)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC; split from P-19 on 2026-12-03 |
| Depends on | P-19 |
| Route | scout (research done here; split into P-26 / P-46 / P-47) |
| Spec | docs/open-questions.md Q157 Q159; docs/adr/0025 |

## Goal
`atomic.Pointer[Config]` and the other generics over a struct work, constraints that are type sets are stubbed, and a Go interface method has an `fResult` twin. (Open classes implementing Go interfaces: P-46. Remaining conversions: P-47.)

## Review (2026-12-03, research refinement)
Checked against `docs/adr/0025`, `tests/golden/go_unsupported/go_unsupported.err`, `docs/dialect.md` line 1538 and Q157 Q159 Q160 Q162 Q164. The ticket as written is **not one scout run**: it joins three independent subsystems (the stub generator and call lowering for generics; the class lowering for open classes; the conversion tables), so it is split:

| Ticket | Content |
|---|---|
| **P-26 (this)** | Q159 struct type arguments, Q157 type-set constraints, generic Go interfaces, `fResult` on interface methods (the binding/stub generator and `GoCalls`) |
| P-46 | Q164 open classes and Kotlin interfaces implementing a Go interface (class lowering, `Base` struct wrappers) |
| P-47 | Q160 arrays, function values with `error`/two results, `*int32`, opaque by-value types, `fResult` of converted results; Q162 `===` of an `error` value (conversion tables, `rt`) |

P-46 and P-47 do not depend on P-26 and can run in any order.

### Design finding for Q159 (the choice ADR-0025 left open)
ADR-0025 rejected "struct by value with a conversion at every bare `T`". There is a third way that needs no conversion: **choose the Go type argument per type parameter from how the Go signature uses it.**
- `atomic.Pointer[T]` uses `T` only as `*T` (`Load() *T`, `Store(*T)`, `CompareAndSwap(old, new *T)`): write the **struct** `Config` as the argument; Kotlin's `Config?` is already the Go `*Config` (`*T` is `T?`, no conversion).
- `slices.SortFunc[S ~[]E, E any](x S, cmp func(a, b E) int)`, `slices.Index`, `sync.Pool`-like APIs use `E` **bare** (and the Kotlin `List<Config>` is a Go `[]*Config`): write the **pointer** `*Config` as the argument; every `E` in the signature is the same Go type as the Kotlin one, no conversion.
- A parameter used both ways (`*T` and bare `T` in one signature) cannot be written without a conversion: stays a diagnostic with the position.
The stub generator sees the signature, so it can record the usage per type parameter (`GoName.typeParams` already orders them, Q159). To verify in step 1: `bind` JSON keeps enough of the type shape to tell `*T` from `T` per parameter, and a generic *type* with both uses (`atomic.Value` is not generic; `list.List[T]` does not exist; check `iter.Seq[T]`, `sync.Map` not generic).

## Scope
- in: Q159 a Kotlin class as a type argument per the shape rule above (`atomic.Pointer[Config]`, `slices.SortFunc[[]*Config, *Config]`); Q157 type-set constraints with a core type (`S ~[]E` as `List<E>`, `M ~map[K]V` as `Map<K, V>`; the instantiation writes the Go slice/map type of the Kotlin argument, here `[]*Config`), named constraints (`cmp.Ordered` as `Comparable<T>` for the basic types), generic Go interfaces (`iter.Seq[V]`: `Sequence`/function type, check which), `fResult` on interface methods (an extension `fun Reader.readResult(..)` in the stub that dispatches statically, or a default body; see decision 2)
- out: Q164 (P-46); Q160 and Q162 (P-47); P-03 knobs (`bind.transitive`, `bind.extra`)

## Deliverables
- ADR-0033 only if the owner picks something other than the shape rule or the extension twin (it extends 0025; otherwise an amendment to ADR-0025)
- stub generator and `GoCalls` changes, goldens: `go_generics_struct` (`atomic.Pointer[Config]` load/store/CAS), `go_generics_slices` (`slices.SortFunc`, `slices.IndexFunc`, `slices.Sort` over `List<Int>`), `go_iface_result` (`reader.readResult`), diagnostics golden for the mixed-use case; `docs/dialect.md` line 1538 shortened; `go_unsupported` expectation updated

## Acceptance criteria
- [x] goldens above pass, `.go` shows no conversion helper for the shape-rule cases
- [x] Q157 (generics half) Q159 dispositioned; the `fResult` half per decision 2
- [x] Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = (a) shape rule. #2 = (a) `fResult` on interfaces as an extension function in the stub. #3 = (a) `cmp.Ordered` as `Comparable<T>`, other type sets stay omitted with a diagnostic.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | How is a Kotlin class written as a Go type argument (Q159) | (a) shape rule: struct where the Go signature uses `*T`, pointer where it uses bare `T`, diagnostic when mixed; (b) always the struct by value with a conversion at every bare `T` (rejected in ADR-0025: copies, aliasing breaks, larger design); (c) always the pointer `*Config` (`atomic.Pointer[*Config]` would load a `**Config`, wrong for the main use); (d) keep the diagnostic and give `atomic.Pointer` etc. hand-written stdlib wrappers | (a): no conversions, no copies, the main use (`atomic.Pointer[Config]`) and `slices.SortFunc` both work, the stub generator already sees the signature. Needs the step-1 check on `bind` JSON; fall back to (d) if that data is missing |
| 2 | `fResult` on interface methods (Q157) | (a) an extension function in the stub on the interface type (`fun Reader.readResult(p)`): static, works for every implementor, a Kotlin class cannot override it (it does not need to: it overrides the plain method); (b) a default method with a body in the `external interface` (Q157: needs a body in an external declaration); (c) no twin on interfaces, only on concrete classes (today) | (a): smallest, no new mechanism; the ticket's "a Kotlin class can implement the `fResult` twin" is then satisfied by implementing the plain method |
| 3 | Type-set constraints without a core type (`cmp.Ordered`, `~int | ~string`) | (a) `Comparable<T>` for `cmp.Ordered` only, others stay omitted with a diagnostic at the call; (b) generate one overload per type set member; (c) keep omitted | (a): `cmp.Ordered` covers `slices.Sort`, `slices.Max`, `cmp.Compare`; (b) explodes the stub size (Q220) |

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-04
- Summary: **Q159** a class as a type argument follows the Go signature (owner decision 1): `gokt-bind` JSON already kept `*T` against bare `T` (no schema change, `DATA_REVISION` stays 5); `PackageStub` classifies every Go type parameter of a function or generic type (`typeTokens`) and writes the new `@GoName(typeParams = "...")` (`stdlib/src/gokotlin/GoName.kt`, `GoStub.typeParams`): `*` the class argument is the struct (`atomic.Pointer[Config]`), plain the pointer (`slices.SortFunc[[]*Config, *Config]`), `!` reported at the call and at `Pointer<Config>()` (`GoCalls.goTypeArguments`, constructor; `TypeMapper.goTypeArgument` for the Go type of a stub class). **Q157** a type parameter with a core type (`S ~[]E`, `M ~map[K]V`) is `List<E>` / `Map<K, V>` in the stub (`TypeMapper.substitutions`, tokens `[]E` / `map[K]V` make the call write the Go slice / map type), `cmp.Ordered` is `kotlin.Comparable<T>` (owner decision 3), other type sets stay omitted; the `fResult` twin of a failing Go interface method is an inline extension function with a Kotlin body (`PackageStub.interfaceTwins`; owner decision 2; an `external` extension is not allowed, so it is inline Kotlin and needs no call lowering; `NOTHING_TO_INLINE` joined the stub `@file:Suppress`). `iter.Seq` stays an external class, functions with it are reported (follow-up P-80).
- Deviations from ticket/spec (+ ADR link): ADR-0025 amended, no new ADR. The mixed-use golden uses `weak.Make` (an argument of a generic type counts as bare, so `*T` plus `Pointer[T]` is mixed); no standard function mixes `*T` and a bare `T` directly. `go_unsupported` now shows the `slices.values` (iterator) diagnostic.
- Findings / open questions added to docs/open-questions.md: Q157 and Q159 dispositioned; Q403 (interface as the argument of a `*T` parameter), Q404 (type parameter named `Int` for an unexported constraint). New ticket P-80 (iterators).
- Verification: `./gradlew check ideStubs` green (golden 292 passed incl. `go_generics_struct`, `go_generics_slices`, `go_iface_result`, `go_generics_mixed`, `go_unsupported`); `:compiler:driver:test` green with new `StubGeneratorTest` cases (type tokens, core types and `Ordered`, interface twin); `bind/` untouched.
- Review fixes (2026-12-04): Q403 an interface as the argument of a `*` type parameter is a diagnostic (`GoCalls.goTypeArguments`, constructor, `TypeMapper.goTypeArgument`; in `go_generics_mixed`); Q404 type parameters named like a Kotlin type are renamed `Int_` (`NameMapper.typeParam`, also in the `typeParams` tokens) and an unexported constraint omits the declaration (`rand.N`); unit test in `StubGeneratorTest`.

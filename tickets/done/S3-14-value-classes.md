# S3-14 · `value class`

| Field | Value |
|---|---|
| Stage / WP | S3.14 (plan) |
| Depends on | S3-01 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#type-mapping-decision |

## Goal
Compile `@JvmInline value class`-style single-property value classes to named Go types.

## Scope
- in: `value class UserId(val raw: String)` -> `type UserId string`; members as value-receiver methods; `init` validation in constructor func; interface implementation (boxing = Go interface holding the named type); `toString`, `equals` (Go `==`); use as map key; nullable `UserId?` -> `*UserId`.
- in: reuse `InlineClassDeclarationLowering` from backend.common as a base (mangling of functions taking value classes is not needed: Go named types are distinct).
- out: multi-field value classes (unsupported diagnostic); generic value class (S3-13 follow-up); export concerns (S6).

## Deliverables
- `tests/golden/value_class.kt` + `.out` + `.go` (new) – wrapper with validation, method, interface impl, map key
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ValueClassLowering.kt` (new)
- `docs/dialect.md` – "Value classes"

## Acceptance criteria
- [ ] `value class UserId(val raw: String)` emits `type UserId string` and `func (u UserId) Raw() string`
- [ ] constructor with `init { require(...) }` -> `NewUserId(raw string) UserId` containing validation
- [ ] `f(UserId("a"))` and `f("a")` are distinct overloads/types (compile-time)
- [ ] `Map<UserId, Int>` keyed by value class behaves by value
- [ ] value class implementing an interface passes as interface value
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Value classes are Go values: no pointer receivers, no `self` field, cannot be open (frontend).
- `require` in init needs S4/S2-09; until available use an explicit `throw`-free case in the first golden and add the failing case after S4-02.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: a single-property `value class` is the Go named type of its property (`type UserId string`), with value receivers. `ClassCodegen.declareValue` emits the type, the default getter `Raw()` (`return string(u)`), the constructor `NewUserId(raw string) UserId` (`u := UserId(raw)`, then the initialisers and `init` blocks on `u`), the members and the markers of sealed interfaces. `selector` reads the property as the conversion `string(u)`. `TypeMapper.classType` maps the class to its named type (nullable: `*UserId`, a box as for `Int?`), `boxedElem` includes it, `keyProblem` accepts a value class over a primitive or `String` as a map key, and `IrToGo.referenceEquality` compares two values with Go `==`. `GoNames.hasAccessorMethods` is true for a value class (its getter is a method). `DataClassLowering` also places the generated `equals`/`hashCode`/`toString` of a value class (origin GENERATED_INLINE_CLASS_MEMBER). A multi-property value class is reported by `ValueClassGuard` (new, `compiler/frontend-bridge`) before fir2ir, which otherwise throws "Value class has no representation". Goldens `value_class` (run) and `value_class_unsupported` (diagnostic, LineCoverageTest for `value_class`). `docs/dialect.md`: "Value classes".
- Deviations from ticket/spec (+ ADR link):
  - `ValueClassLowering.kt` was not written: the value class is emitted directly by `ClassCodegen` (it is a type and a constructor, not an IR rewrite). `InlineClassDeclarationLowering` was not run: the common lowering erases the class to its underlying type, which removes the named Go type that the acceptance criteria require (`f(UserId)` and `f(String)` distinct). It was not run; the decision rests on its erasure scheme (written for the JVM/Wasm inline class representation).
  - The failing `require` in `init` is not in the golden (S2-09 needs S4-02): Q119. The golden has a passing `init`.
  - Not in this ticket: a generic value class, a var property, a secondary constructor, a value class in a `Map` key when its property is not primitive or `String` (all reported, see dialect.md).
- FIR usage: `compiler/frontend-bridge/.../frontend/ValueClassGuard.kt` imports Kotlin FIR internals (fir2ir throws "Value class has no representation" for a multi-property value class). Listed in ADR-0001 (internal-API table, "Added in S3-14").
- Findings / open questions added to docs/open-questions.md: Q119
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=value_class` and `-Pcase=value_class_unsupported` PASS; `mise exec -- ./gradlew check :stdlib:checkStdlib` 94 passed, 0 failed (BUILD SUCCESSFUL); rt gofmt/vet clean.

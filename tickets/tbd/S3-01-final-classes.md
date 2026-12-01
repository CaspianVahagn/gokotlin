# S3-01 · Final classes: constructors, `init`, properties, accessors

| Field | Value |
|---|---|
| Stage / WP | S3.1 (plan) |
| Depends on | S1-10 |
| Route | scout |
| Spec | docs/spec/04-type-system.md#final-class-s3-01 |

## Goal
Compile final Kotlin classes (primary/secondary constructors, `init`, properties with backing fields, custom accessors) to Go structs with `NewX` constructor funcs and pointer-receiver methods.

## Scope
- in: primary + secondary constructors, `init` blocks and property initialisers in declaration order, `val`/`var` fields, custom getter/setter (`X()` / `SetX(v)`, unexported backing field `x_`), `lateinit`, member functions, visibility mapping (D22), `private`/`internal` constructor -> `newPoint`.
- in: final-class type mapping: class ref = `*T`, nullable = `*T` + nil (D11).
- in (moved from S2-02): `with(p) { x + y }` / `p.run { }` / `p.apply { }` on a class instance read fields through plain selectors, no closure (golden `scope_fns_class`)
- out: `open`/`abstract`/`override`/`super` (S3-06); interfaces (S3-05); data classes (S3-02); objects/companions (S3-03); generics (S3-13); `equals`/`toString` generation (S3-12).
- out: export-to-Go concerns (S6: `@GoName` on public overloads, `NewX` API stability) are not POC; overloaded constructors use S1-10 internal mangling only.

## Deliverables
- `tests/golden/classes_basic.kt` + `.out` + `.go` (new) – Point, class with init order, custom accessors
- `tests/golden/classes_ctor.kt` + `.out` (new) – secondary constructors, `lateinit`, delegating `this(...)`
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ClassLowering.kt` (new) – class -> struct + constructor func + methods; reuse `InitializersLowering`, `PropertiesLowering`, `LateinitLowering` from backend.common
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ClassCodegen.kt` (new) – struct/method decl emission
- `docs/dialect.md` – section "Classes"

## Acceptance criteria
- [ ] `class Point(val x: Int, var y: Int) { fun len() = x + y }` emits `type Point struct{ X int; Y int }`, `func NewPoint(x int, y int) *Point`, `func (p *Point) Len() int` (exact shape in `classes_basic.go`)
- [ ] init blocks and property initialisers run in declaration order, output proven by `.out`
- [ ] custom getter/setter produce `X()` / `SetX(v)` and unexported `x_`; plain properties are direct fields
- [ ] secondary constructors delegate to the primary; each becomes a distinct constructor func (S1-10 mangling)
- [ ] `private`/`internal` members and constructors emitted unexported
- [ ] class without declared `toString`/`equals` gets no `String()`/`Equals` method
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Struct copy: never copy a class struct by value; always construct and pass `*T`.
- Primary-constructor `val` params become fields in parameter order; constructor body = initialisers, then init blocks, interleaved as declared.
- Name clash: field `X` vs method `X()` for custom accessors is why the backing field is `x_`.
- Update `docs/dialect.md`: class = struct + pointer, constructors are `NewX`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result

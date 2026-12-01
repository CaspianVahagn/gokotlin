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
- [x] `class Point(val x: Int, var y: Int) { fun len() = x + y }` emits `type Point struct{ X int; Y int }`, `func NewPoint(x int, y int) *Point`, `func (p *Point) Len() int` (exact shape in `classes_basic.go`)
- [x] init blocks and property initialisers run in declaration order, output proven by `.out`
- [x] custom getter/setter produce `X()` / `SetX(v)` and unexported `x_`; plain properties are direct fields
- [x] secondary constructors delegate to the primary; each becomes a distinct constructor func (S1-10 mangling)
- [x] `private`/`internal` members and constructors emitted unexported
- [x] class without declared `toString`/`equals` gets no `String()`/`Equals` method
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Struct copy: never copy a class struct by value; always construct and pass `*T`.
- Primary-constructor `val` params become fields in parameter order; constructor body = initialisers, then init blocks, interleaved as declared.
- Name clash: field `X` vs method `X()` for custom accessors is why the backing field is `x_`.
- Update `docs/dialect.md`: class = struct + pointer, constructors are `NewX`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: final classes are Go structs behind `*T` (nullable: the same pointer, `nil` as null). `lower/ClassLowering.kt` (runs right after the inliner) moves property initialisers and `init` blocks into the constructors in declaration order (a small `InitializersLowering` of our own, see Q86), drops the `Any()` delegation and removes the `<receiver>` temporary of `p.y++` / `p.y += 2`. `codegen/ClassCodegen.kt` emits the struct, one `NewX(...) *X` function per constructor (leading plain field stores are the struct literal, `this(...)` delegation calls the other constructor function), methods with a pointer receiver, custom accessors as `X()` / `SetX(v)` with the field `x_`, and the uses (member calls, field selectors, `NewX(...)`, `p == null`, pointer `==`). `GoNaming` got class, constructor, field and method names (per-class member scope, overload mangling, receiver name reserved against locals); `TypeMapper` maps a user class through a thread-local name lookup (`withClassNames`). `IrToGo` dispatches `IrClass`/members and implements `ClassHost`; the other lowerings (`ForLoops`, `IntrinsicLowering`, `RangeContains`, `ReturnableBlocks`, `ExpressionToStatement`, `DefaultArgs`) now also see constructors (constructor calls get call-site defaults). Goldens: `classes_basic`, `classes_ctor`, `classes_naming`, `classes_unsupported` (.err), `scope_fns_class`. `docs/dialect.md` "Classes (S3-01)".
- Deviations from ticket/spec (+ ADR link): `InitializersLowering`, `PropertiesLowering` and `LateinitLowering` of backend.common are not reused (they need a JVM/Wasm backend context; the needed part is ~60 lines, Q86); `lateinit` is an unchecked plain field (Q85). `DriverTest` used `class A` as its example of an unsupported declaration, now `open class A`. Extra golden cases (`classes_naming`, `classes_unsupported`) beyond the deliverables. No ADR needed (no divergence from spec 04).
- Findings / open questions added to docs/open-questions.md: Q85, Q86
- Verification: `./gradlew build` (JVM tests + 63/63 golden) green; `./gradlew goldenTest` 63 passed; gofmt/vet run per case by the runner; `(cd rt && go vet ./... && go test ./...)` ok.

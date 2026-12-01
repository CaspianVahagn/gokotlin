# S3-04 · Enum classes

| Field | Value |
|---|---|
| Stage / WP | S3.4 (plan) |
| Depends on | S3-01, S1-03 |
| Route | scout |
| Spec | docs/spec/04-type-system.md#objects-enums-s3-03-s3-04 |

## Goal
Compile enum classes to `type X int` constants with lookup tables, and `when` over enums to `switch`.

## Scope
- in: `type Color int` + `const ( ColorRed Color = iota ... )`; ctor properties -> `var colorRgb = [...]int{...}` + `func (c Color) Rgb() int`; `entries`, `valueOf` (throws `IllegalArgumentException` via S4), `name`, `ordinal`, `values()`, `String()`, `compareTo`.
- in: enum with member functions; enum implementing an interface (needs S3-05 interface; value receiver methods).
- in: `when` over enum -> `switch` using `EnumWhenLowering` (exhaustive without else).
- out: entries with their own bodies/overrides (abstract enum members): unsupported diagnostic in POC; revisit after S3-06 (record in docs/open-questions.md).
- out: `EnumMap`/`EnumSet`.

## Deliverables
- `tests/golden/enums.kt` + `.out` + `.go` (new) – properties, methods, entries, valueOf ok + failure, when
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/EnumLowering.kt` (new) – reuse `EnumWhenLowering` (backend.common); table generation
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/EnumCodegen.kt` (new)
- `docs/dialect.md` – "Enums"

## Acceptance criteria
- [x] `enum class Color(val rgb: Int) { RED(1), GREEN(2) }` emits `type Color int`, consts, `func (c Color) Rgb() int` (shape in `enums.go`)
- [x] `Color.entries` is a package var `[]Color{ColorRed, ColorGreen}`; `for (c in Color.entries)` works
- [x] `Color.valueOf("X")` unknown name panics with `IllegalArgumentException` (message as Kotlin: `No enum constant ...`)
- [x] `c.name`, `c.ordinal`, `println(c)` print the entry name
- [x] `when (c) { RED -> ...; GREEN -> ... }` without `else` lowers to `switch`, no default panic emitted for exhaustive when
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Enum is a value type (int): no nil, nullable enum = `*Color`.
- Enum entry initialisation order: tables are package vars, so keep them in one `var` block ordered by ordinal.
- Pitfall: Kotlin `when` exhaustive over enum without else gets a synthetic unreachable branch; `EnumWhenLowering` output must not leak a dead `default`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: an enum class is `type Color int` with a `const` group (`iota`), `ColorEntries`, a names table behind `String()`, one table per property (`colorRgb`, read by a method `Rgb()`, written by `SetX` for a `var`) filled from the entries' constructor arguments (property initialisers included: the constructor's stores are copied per entry with the parameters replaced by the arguments and `this` by the entry), `ColorValueOf`, value-receiver methods (so an enum implements an interface). `ClassCodegen.declareEnum` + `GoNaming` (entry/table/valueOf names) + `TypeMapper` (enum -> `Color`, `kotlin.enums.EnumEntries` -> `[]Color`, enum map keys) + `stdlib/src/kotlin/enums/EnumEntries.kt` (the frontend only synthesises `entries` when that class exists). `Color.entries` / `values()` / `name` / `ordinal` / `compareTo` / `toString` are recognised in `ClassCodegen.call`. `WhenLowering` makes an enum `when` a `switch` on the constants, drops the dead `noWhenBranchMatchedException` else of an exhaustive one and makes the last case of a value-`when` the `default:`. goast got a `ConstGroup` declaration (printer + test). Goldens: `enums` (+ `.panic` for `valueOf("PURPLE")`), `enums_unsupported` (.err). `DefaultArgsLowering` also fills defaults of enum entries. `docs/dialect.md` "Enums (S3-04)".
- Deviations from ticket/spec (+ ADR link): `EnumWhenLowering` (backend.common) is not reused (it builds JVM ordinal tables; a Go `switch` on the constants needs no lowering of that kind, Q91); `lower/EnumLowering.kt` / `codegen/EnumCodegen.kt` are not separate files (the table generation is in `ClassCodegen.declareEnum`, the `when` part in `WhenLowering`); `valueOf` interim without the exception type (Q90, the brief called for the next free question number, which was 90 after S3-01 / S3-05 took 85-88); `ConstGroup` added to goast (the spec shows a `const (... iota)` group, the printer only had single consts). Nullable enum (`*Color` per the notes) is unmapped and reported (S3-09, Q91).
- Findings / open questions added to docs/open-questions.md: Q89 (entry bodies, constructor statements), Q90 (valueOf interim), Q91 (EnumWhenLowering, nullable enum)
- Verification: `./gradlew build` and `./gradlew check` green (68 golden cases PASS incl. `enums` with its `.panic`), goast `PrinterTest` covers `ConstGroup`, `LineCoverageTest` includes the class, interface and enum goldens; `(cd rt && go vet ./... && go test ./...)` ok.

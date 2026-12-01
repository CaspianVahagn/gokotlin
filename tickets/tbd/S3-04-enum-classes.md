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
- [ ] `enum class Color(val rgb: Int) { RED(1), GREEN(2) }` emits `type Color int`, consts, `func (c Color) Rgb() int` (shape in `enums.go`)
- [ ] `Color.entries` is a package var `[]Color{ColorRed, ColorGreen}`; `for (c in Color.entries)` works
- [ ] `Color.valueOf("X")` unknown name panics with `IllegalArgumentException` (message as Kotlin: `No enum constant ...`)
- [ ] `c.name`, `c.ordinal`, `println(c)` print the entry name
- [ ] `when (c) { RED -> ...; GREEN -> ... }` without `else` lowers to `switch`, no default panic emitted for exhaustive when
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Enum is a value type (int): no nil, nullable enum = `*Color`.
- Enum entry initialisation order: tables are package vars, so keep them in one `var` block ordered by ordinal.
- Pitfall: Kotlin `when` exhaustive over enum without else gets a synthetic unreachable branch; `EnumWhenLowering` output must not leak a dead `default`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result

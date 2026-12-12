# P-247 · KDoc as Go doc comments; constants in the form the author wrote (`1 << 10`, `1_000_000`, `0o700`)

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | — |
| Route | major |
| Spec | frontend-bridge (KDoc is in FIR/PSI; ADR-0001 internal API list), goast printer (comments), `const val` emission |

## Goal
Exported Go has `go doc` text, and constants stay recognisable.

## Scope
- in: (1) KDoc on top-level and member declarations (class, function, property, constructor, enum entry) → a Go doc comment on the generated declaration, in Go style (`// Name does ...` first sentence kept as written; `@param`/`@return` as plain lines; Markdown left as is). Also on export-to-Go output (ADR-0030). (2) `const val` and constant initializers: if FIR still holds the unevaluated initializer of a `const val` (check before building), print shifts, underscores and radix as written (`1 shl 10` → `1 << 10`, `0b1010`, `0x7f`, `1_000_000`); else record why not and skip (2).
- out: ordinary `//` comments inside bodies (no IR anchor; record a Q row).

## Acceptance criteria
- [x] golden with KDoc on each declaration kind; `go doc` on the generated package shows it (a test or the export e2e case)
- [x] golden for constants as written, or a completion note explaining why FIR does not keep them
- [x] ADR-0001 internal-API table updated if a new FIR/PSI API is used
- [x] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Found by the DOC-05 pilot (comments not carried over, `KIB = 1L shl 10` printed as `1024`).

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-12
- Summary:
  - New `frontend/SourceForms.kt` (bridge). `SourceForms` is keyed by the IR declarations of the user's files: `doc(d)` and `constForm(p)`. No FIR type leaves the bridge.
    - KDoc is read after fir2ir through `IrMetadataSourceOwner.metadata` (`FirMetadataSource.fir.source`). It is the `DOC_COMMENT` child of the declaration's LightTree node, and a property of the primary constructor uses its parameter's node. Enum entries are matched by name in the FIR class.
    - `kdocLines` strips `/**`, `*/` and the leading `*`. The text stays as written (first sentence, `@param` / `@return` lines, Markdown, `[links]`).
  - Constants: fir2ir replaces a property's FIR initializer with `FirExpressionStub`, so `SourceFormsCollector.constDrafts` reads the initializers of the integer `const val`s before fir2ir. The drafts are resolved afterwards to `ConstForm`:
    - `Literal`: the written text as a Go literal (`L` dropped, `__` collapsed, checked against the value); otherwise the decimal value.
    - `Unary`: `-` `+` `^`. `Binary`: `+ - * / % & | ^ << >>`.
    - `Ref`: another integer const of the program.
    - `Session` passes the forms in `FrontendResult.Success.sourceForms`; `Driver` hands them to `IrToGo`.
  - Backend:
    - goast: `doc` on `FuncDecl`, `TypeDecl`, `VarDecl`, `ConstDecl`, `ConstSpec`, `Field` and `Method`. The printer writes `// text` lines before the declaration and its `//line` directive.
    - `ClassHost.doc` with FileGen's override: a getter falls back to its property's KDoc. It is attached to top-level functions (the exported wrapper of a `@Throws` function), properties (`var` / `const`), classes (struct, the interface of an open class, a value class, an enum type and its entries, an interface and its methods, an object's value), constructors, methods, lifted generic members, accessor methods and struct fields (a field only when the property has no accessor methods), enum methods and companion functions / consts / lazy getters.
    - `IrToGo.constSource` evaluates the form with Go's exact constant arithmetic (BigInteger, each step within int64, shift count 0..64, no division by zero) and uses it only when it equals the folded IR value. Otherwise the value is written: `1 shl 64` (0 in the dialect), `Long.MAX_VALUE + 1`, `ushr`, calls.
    - References: an `Int` const may refer to `Int` consts, and a `Long` const to `Int` / `Long` consts that are top-level or companion consts. A Byte / Short const takes literals only. A const as written keeps its declared Go type unless it is Go's default.
  - Goldens:
    - `kdoc_comments`: every declaration kind, a block comment and a line comment that stay out, and `@Throws`.
    - `const_source_form`: shift, a Long ref chain, hex, binary, `_`, negative, and/or, `inv`, Byte, division, an Int ref inside a Long, a companion ref, and the fallbacks `1 shl 64`, a wrap and `ushr`.
    - Existing goldens now show `int64_semantics` (`2147483647 + 1`, `K - 1`, `1 << 40`, `MAXI - 1`, `3_000_000_000 * 4`), `12_000_000_000` and `1 << 40`, plus one KDoc picked up in an existing golden.
  - Export: the `tests/interop/export_naming` Kotlin sources gain KDoc, and the new `doc_test.go` runs `go doc -all ./gen/core <symbol>` for 9 symbols and checks the text, and that no `//line` shows.
  - Unit tests: `SourceFormsTest` (KDoc of every kind incl. a constructor property, integer forms, Go reading of literals); `CallLoweringTest` now expects `const BIG int64 = 1 << 40`.
  - Docs: `docs/dialect.md` (const table rows and the "Integer constants as written" bullet; the Export section's "Doc comments" paragraph); the ADR-0001 internal-API table has a `SourceForms` row.
- Deviations from ticket/spec (+ ADR link):
  - gofmt reformats a doc comment that ends in a directive: it puts a `//` line between the KDoc text and the `//line` directive. `go doc` does not show it.
  - Overrides without their own KDoc and the primary constructor (whose KDoc is the class's) get no comment.
  - No ADR.
- Findings / open questions added to docs/open-questions.md: Q600 (`//` comments in bodies, KDoc of locals and of overrides).
- Verification: the same runs as P-245 (`goldenTest -PupdateGolden`, then `goldenTest`, no `.out` change). `interopTest -Pcase=export_naming` passes; with a deliberately wrong expectation it fails, so the `go doc` check runs. Module tests are green. `launcherSync` puts the launcher's KDoc into `gokt/` (649 comment lines), and `launcherCheck` is OK. Counts: 25 Go doc comments in the new golden `kdoc_comments`. Existing goldens: 9 `const` initializers now as written, 1 doc comment.

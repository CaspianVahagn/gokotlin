# P-245 · Rename a Kotlin name only on a real Go clash (not `bytes_` without an import of `bytes`, not a local named like its own package)

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | — |
| Route | major |
| Spec | plan §3.2 naming, `GoNames.kt`, keyword escaping, import-name collision handling |

## Goal
A Kotlin identifier keeps its name in Go unless it really clashes with a Go keyword, a predeclared identifier that is used in that scope, or a package name imported by that file.

## Scope
- in: audit the reserved-name sets: a parameter or local is renamed for an imported package only when the file imports it (and ideally only when the scope uses it); the package's own name is never a clash; predeclared identifiers (`len`, `string`, `error`, ...) only when shadowing would break generated code in that scope.
- out: exported-name clashes between declarations (`_2`, unchanged).

## Acceptance criteria
- [x] docs-pilot cases: parameter `bytes` with no `bytes` import keeps `bytes`; local `greeting` in package `greeting` keeps `greeting` (golden)
- [x] count of identifiers ending in `_` in goldens/genki before/after; no golden `.out` change; `go vet` clean
- [x] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Found by the DOC-05 pilot.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-12
- Summary:
  - `GoNaming.nameLocals` (backend `codegen/GoNames.kt`) still names every local conservatively, and now also records the name it wanted for each local that was escaped only for a "soft" reason (a predeclared identifier, an import qualifier, the file's own package, a package-level name, the receiver, `ctx` in suspending code), never for a hard one (a Go keyword, `_`, `_t<n>`, `nil` / `true` / `false`, an invalid identifier, a name another local of the scope already has).
  - `IrToGo.generateFile` generates each file twice. After the first pass, a soft local keeps its Kotlin name unless a Go top-level declaration of its Kotlin top-level declaration (the function, the class's struct, constructors and methods, ...) contains both the escaped and the wanted name (`goast/ScopeNames.of`: the identifiers in scope position, not selectors, field keys of struct types, method names, labels or literals). The second pass uses the relaxed names. A unit takes the second pass's declarations only when each Go declaration is the first one with exactly the asked renamings and nothing else (`ScopeNames.renamedOnly`: a bijection over the scope names, everything else equal, including `//line` positions); otherwise the unit keeps the first pass and its names are restored. Diagnostics, imports and `@GoEmbed` uses come from the first pass, and nothing is relaxed in a file with an error.
  - Result: `bytes`, `copy`, `make`, `init`, `ctx`, `time`, `tls`, `byte`, `total` (a local in `func total`), the constructor parameters `NewSq(s int)` (named like the receiver of the methods), and `greeting` in package `greeting` are kept. `len_`, `strings_`, `sum_` next to `Sum(...)`, `util_` next to `util.Twice`, `nil_` and keywords stay escaped.
  - Goldens: `naming_real_clash` (kept and escaped locals side by side) and `naming_own_package` (three files in packages `greeting`, `util` and main: `greeting := ...` and a parameter `util` kept where package `util` is not used, `util_` where it is). Unit test `goast/ScopeNamesTest`.
  - Docs: `docs/dialect.md` Names (two table rows, the paragraph after the table); `docs/close_questions.md` Q58 marked superseded.
- Deviations from ticket/spec (+ ADR link): the check is per Go top-level declaration, not per innermost scope: a local is still renamed when its Go function also uses the name it would hide, even if the use is outside the local's block (recorded in Q599). The struct field behind accessor methods (`label_` next to `Label()`) is a naming convention, not a clash, and is unchanged; it is now most of the remaining `ident_` (Q599). No ADR: the naming rules of plan §3.2 are unchanged, only fewer locals are escaped.
- Findings / open questions added to docs/open-questions.md: Q599.
- Verification:
  - `goldenTest -PupdateGolden`: 473 passed. 43 golden `.go` changed (130+/128- lines), and no `.out` changed. `goldenTest` (no update) is green, and gofmt and `go vet` are clean in every case (runner stages).
  - `:compiler:goast:test`, `:compiler:frontend-bridge:test`, `:compiler:backend:test` and `:compiler:driver:test` are green. `launcherSync` regenerates 29 files of `gokt/` (the locals `bytes`, `copy`, `error`, `main`, `template`, `sha256` are kept, along with the KDoc of P-247), and `launcherCheck` is OK.
  - `ident_ (renamed)` (`/tmp/gokt-measure.py`, lines matching): 445 before, 334 after over the goldens that existed before (−111, −25%). The four new goldens add 20, all real clashes or accessor fields. Of the 334 left, about 230 are accessor backing fields; the rest are keywords, `nil_` and real uses (`len_`, `path_`, `fmt_`, `util_`, `sum_`, receivers used in constructors). Genki's gen/ was not rebuilt: the brief forbids touching genki, so the genki count (baseline 2572) is for the sentinel to take.

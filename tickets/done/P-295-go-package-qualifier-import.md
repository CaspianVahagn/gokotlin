# P-295 · A Go package as a qualifier: `import go.crypto.sha256` then `sha256.new()` (GK-028)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, re-verified v0.7.1-alpha) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/06-go-interop.md (imports); plan §3.2 (naming) |

## Goal
`import go.crypto.sha256` resolves, and `sha256.new()` compiles to `sha256.New()`.

## Scope
- in: a package-qualifier form for Go packages, e.g. a synthetic `object` per Go package in the stubs (genki suggestion) or a frontend import rule; clashing names (`json.marshal` / `yaml.marshal`) readable side by side; Go output uses the package name (`sha256.New()`), never an object value
- in: the P-165 diagnostic (`Go packages are imported with .* or by member`) is replaced where the qualifier form now works
- out: Kotlin packages as qualifiers (Kotlin rule)

## Acceptance criteria
- [x] golden `go_package_qualifier`: `import go.crypto.sha256` + `sha256.new()`, `import go.encoding.json` + `json.marshal(..)` next to a member import of a clashing name, aliasing (`import go.encoding.json as js`)
- [x] the Go is `sha256.New()` / `json.Marshal(..)`, no extra declarations
- [x] ADR (the qualifier mechanism), `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-028 (minor), open since v0.3; Q502 (P-165 made it a clear diagnostic). Workaround in genki: member imports (`StageScope.kt`, `ServerTest.kt`). Source: `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` GK-028.

## Completion note
- Date: 2026-12-13
- Summary: [ADR-0051](../../docs/adr/0051-go-package-qualifier.md). The stub generator (`launcher/src/main/kotlin/StubGen.kt`, regenerated into `gokt/` with `launcherSync`) ends the file of every bound package that has functions, variables or constants with ``@GoName(recv = "package") external object `package` `` (the same declarations once more, without `external`; `toString`/`hashCode`/`equals` left out) and writes `go/<path>@qualifier.kt` with ``typealias sha256 = go.crypto.sha256.`package` `` in the Kotlin package above. No qualifier for a types-only package, a last name `go`, a name the package above declares or two packages would take. Every stub file suppresses `PACKAGE_CONFLICTS_WITH_CLASSIFIER` and `WRONG_INITIALIZER_OF_EXTERNAL_DECLARATION`. The new first lowering `GoPackageQualifierLowering` (backend) turns a call / getter / setter / reference of an object member on the qualifier into the top-level twin of the same stub file, so the Go is `sha256.New()`, `json.Marshal(..)`; any other use of the object (a value, `with`, `::class`, `toString()`, a declaration of its type) is an `unsupported:` diagnostic. `ImportDiagnostics` (bridge): a type after a qualifier (`json.Decoder`) gets its import as a hint; two qualifiers of one name (`math/rand`, `crypto/rand`) get the alias hint and the follow-on errors at the uses are dropped. P-165's diagnostic stays for packages without a qualifier.
- Goldens: new `go_package_qualifier` (sha256 `new`/`sum256`/`Size`/`BlockSize`; `json.marshal` next to member import `xml.marshal`; alias `js`; `math/rand` as `rand` and `crypto/rand` as `crand`, Go `rand` / `rand2`; a backticked + `;` import and a two-line import; a local shadowing a qualifier, Q161) and `go_package_qualifier_unsupported` (.err); `go_package_import_qualifier` (.err) now covers the types-only package, the type hint and the conflicting qualifiers; `go_package_import_formatting` (.err) keeps P-199's forms on types-only packages (`hash`, `encoding`).
- Deviations: Q502 closed row in `docs/close_questions.md` uses its existing 5-column format; docs site (`../gokotlinDocs`) not updated, excluded by the brief (Q751).
- Findings / open questions added to docs/open-questions.md: Q748 (types through the qualifier), Q749 (qualifier name `v3` of versioned paths), Q750 (stub size and build cost, measured), Q751 (docs site). Q502 closed.
- Verification (2026-12-13, tree copy gokotlin-P-295): `goldenTest -Pcase=` go_package_qualifier, go_package_qualifier_unsupported, go_package_import_qualifier, go_package_import_formatting, and the import goldens aead_nil_additional_data, ambiguity_qualified, bytearray_any_boundary, channels, class_literal_simple_name, concurrent_context, concurrent_coroutine_interop, concurrent_group, concurrent_named_imports, concurrent_select, concurrent_suspend_bridge, concurrent_sync, ctx_http, destructuring_unresolved_extension, destructuring_unresolved_scopes, import_alias_go, go_qualifier_shadow, go_import_unbound, go_import_unbound_formatting, chan_named_import, ext_star_imports_together: all PASS. `:compiler:driver:test --tests gokotlin.driver.stubgen.*` (84) PASS; `:compiler:frontend-bridge:test --tests ImportDiagnosticsTest` PASS; launcher unit tests PASS; `launcherSync` then `launcherCheck` PASS (`check-launcher: OK`, the launcher builds against stubs with qualifiers, gokt/ up to date).

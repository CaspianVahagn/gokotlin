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
- [ ] golden `go_package_qualifier`: `import go.crypto.sha256` + `sha256.new()`, `import go.encoding.json` + `json.marshal(..)` next to a member import of a clashing name, aliasing (`import go.encoding.json as js`)
- [ ] the Go is `sha256.New()` / `json.Marshal(..)`, no extra declarations
- [ ] ADR (the qualifier mechanism), `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-028 (minor), open since v0.3; Q502 (P-165 made it a clear diagnostic). Workaround in genki: member imports (`StageScope.kt`, `ServerTest.kt`). Source: `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` GK-028.

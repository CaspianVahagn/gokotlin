# P-103 · Go imports whose package name differs from the last path element (`tea`, `uv`): alias in generated Go

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q444); no longer blocks P-102a (huh path), dependency of P-109 |
| Depends on | S5-04 (stubs), S5-07 (calls) |
| Route | scout |
| Spec | ADR-0009 (stubs), `compiler/goast/.../Imports.kt` (`ImportRegistry.use(path, packageName)`) |

## Goal
`import go.charm.land.bubbletea.v2.*` produces Go that compiles: the import is written with the package's real name (`tea "charm.land/bubbletea/v2"` or the path with the name the code uses).

## Scope
- in: `gokt-bind` already sees `types.Package.Name()`; carry it into the stub (annotation member next to `pkg`, schema version bump if the JSON changes) and pass it to `ImportRegistry.use` wherever a Go type or function of that package is written (`IntrinsicCodegen`, type mapping, `GoNamedType`); a golden with a package whose name differs (`charm.land/bubbletea/v2` is not available offline: a small Go module under `tests/` whose directory is `foo-go` and whose package is `foo`, or `gopkg.in/yaml.v3`); the existing `/vN` rule stays
- out: renaming of local qualifiers (Q161)

## Acceptance criteria
- [ ] a stub of a package named differently from its path compiles and runs in a golden / e2e case; no alias where the names agree (existing goldens byte-identical)
- [ ] `charm.land/bubbletea/v2` (`tea`) and `github.com/charmbracelet/ultraviolet` (`uv`) generate `go vet`-clean imports (checked in the P-109 spike project)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Spike evidence: Q444. The spike patched the import lines by hand (`patch-and-build.sh` in the P-102 scratch directory).

## Re-evaluation on the huh path (P-102 rework, ADR-0040)
huh itself compiles (`huh`, `spinner`, `lipgloss` are named like their paths); the alias only matters when a Bubble Tea type (`tea`, `uv`) is written in generated Go, i.e. when user code implements `tea.Model` / `huh.Field` or names `Msg`. Standalone fix; dependency of P-109.

## Completion note
- Date: 2026-12-07
- Summary: the generated Go qualifies a package with its package clause name, not the last element of the import path. `gokt-bind` writes `pkgName` on a named `TypeRef` (only when it differs from the path's last element, a `/vN` element skipped; additive optional key, no schema bump, `DATA_REVISION` 7 invalidates cached bindings). The stubs carry it as `@GoName(pkgName = ...)` / `@GoNamedType(pkgName = ...)` (own package from `BindPackage.name`, unbound packages from the reference; emitted only where it differs from `ImportRegistry.defaultName(path)`, so existing stubs and goldens are byte-identical). The backend (`GoStub.pkgName`, `GoCalls`, `TypeMapper.withGoQualifier`, `goQualifiers`) passes it to `ImportRegistry.use(path, name)`; the import line has no alias (Go resolves the path to the package clause name); an alias appears only on a collision (`name2`), as before. Tests: e2e `go_package_names` (`tui-go` is `tui`, `clock-go/v2` is `clock`: Kotlin classes implementing Go interfaces, calls, a typed value), `StubGeneratorTest` (annotation, opaque package, agreeing names add nothing), `TestPackageNameOfReferencedType` in `bind/internal/walk`.
- Deviations from ticket/spec (+ ADR link): none; no schema version bump because the JSON change is an additive optional key (noted in spec 06). No new ADR.
- Findings / open questions added to docs/open-questions.md: Q444 resolved. Spike (`tui`, regenerated): `tea.Model` / `uv.Event` now compile-resolve; what remains is Q445 (`Init() func() uv.Event` vs `tea.Cmd`, P-104) and Q446/Q447 (P-105).
- Verification: `./gradlew :cli:installDist`; `./gradlew e2eTest -Pcase=go_package_names` (pass); `./gradlew check` (pass, includes goldenTest and launcherCheck: `gokt/` unchanged); `./gradlew e2eTest` (13 passed); `(cd bind && go vet ./... && go test ./...)` pass; docs site republished.

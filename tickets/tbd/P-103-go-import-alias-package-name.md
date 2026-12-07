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
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:

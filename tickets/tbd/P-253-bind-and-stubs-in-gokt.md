# P-253 · Binding and stub generation in the native `gokt`; stubs written once per cache key

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12) |
| Depends on | P-252a |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md (bind = 14 % of a genki build on a cache hit); ADR-0036 (bind cache key); P-173, P-183, P-188 (stub writing rules); `driver/` `BindRunner`, `BindingCache`, `GoBindings`, `stubgen/` (1.7 k lines), `frontend/SourceNames` |

## Goal
`go list`, `gokt-bind`, the binding cache and the Kotlin stub generation run in the native `gokt`; the generated stubs are kept per binding-cache key and the compiler JVM reads finished stub files instead of rebuilding them from JSON on every build.

## Scope
- in: port `BindRunner`, `BindingCache`, `GoBindings` and `stubgen` (JSON -> Kotlin stubs, `NameMapper`, `TypeMapper`, `NonNullSymbols`) to `launcher/`; stubs stored in the shared cache next to the binding JSON, written only when the key changes (P-188: unchanged files are not rewritten); the import scan that decides which Go packages to bind done with a real Kotlin lexer in the launcher (no regex over Kotlin source).
- in: the request of P-252 carries the stub directories; the JVM no longer runs `go list` or `gokt-bind` for a build.
- out: pruning the stubs (P-255).

## Acceptance criteria
- [ ] stubs byte-identical to the JVM `stubgen` for every e2e app, the goldens with Go imports, the launcher and genki (cross-check test while both exist; then the JVM `stubgen` is removed or kept only for `gokt-jvm` standalone, decided in the completion note)
- [ ] a warm-cache genki build spends no JVM time in binding (JFR or timing in the completion note; was 14 %)
- [ ] `check`, `e2eTest`, `interopTest`, `-p gradle-plugin check`, `launcherCheck`, bind tests green
- [ ] Definition of Done (CLAUDE.md) satisfied

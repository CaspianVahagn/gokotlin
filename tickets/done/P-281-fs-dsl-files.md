# P-281 · `gokotlin.fs` files and lifetimes: readText, writeText, mkdirAll, exists, copyTree, writeAtomic, withTempDir (spec 08 §3)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#3-os--iofs--gokotlinfs |

## Goal
Common file workflows over `os` / `io/fs` as inline functions with Go's semantics and modes `0o644` / `0o755`.

## Scope
- in: `readText(OrNull)`, `FS.readText`, `writeText`, `appendText`, `forEachLine`, `mkdirAll(path)`, `exists`, `copyFile`, `copyTree`, `writeAtomic`, `withTempDir { dir -> }`; verify U2 (`embed.FS` as `fs.FS`, fallback in §0.9)
- out: walk (P-288), move/delete (rejected, §7.3 #10)

## Acceptance criteria
- [x] golden `fs_dsl` (runs in a temp dir), expected Go per §3.3
- [x] docs page + `docs/dialect.md` (dialect.md done; docs-site page left to the sentinel)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q666 (an inline-folded `FileMode` lands in a temporary) shows here; readability only.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- `stdlib/ext/fs/Fs.kt` (header `os io io/fs path/filepath bufio errors`): `readText`, `readTextOrNull`, `FS.readText`, `forEachLine`, `exists`, `writeText`, `appendText`, `mkdirAll(path)`, `copyFile`, `copyTree`, `writeAtomic`, `withTempDir`; all `inline`. Modes `FileMode("644".toInt(8))` / `("755".toInt(8))` fold to `0o644` / `0o755`. Releases drop their error (`closeResult()`, `removeResult`, `removeAllResult`), the closes that complete a write (`appendText`, `copyFile` destination, `writeAtomic`) are checked; `writeText` is `os.WriteFile`.
- U2 holds (Q693). Finding: the P-248 `defer` shape needs a block-body caller and a plain `try` statement in the Unit bodies (Q692); noise Q694 (P-291).
- Tests: golden `fs_dsl` (temp dir made by the case, prints sizes and contents, embedded `FS` through `readText`, atomic replace and rollback). No e2e: the golden runs the behaviour.
- Docs: `docs/dialect.md` section "Files and lifetimes: gokotlin.fs". No docs-site page created.
- Verification: `goldenTest -Pcase=fs_dsl`, `:stdlib:checkStdlibExt`, `goldenTest -Pcase=sql_dsl`, `goldenTest -Pcase=json_dsl` pass.

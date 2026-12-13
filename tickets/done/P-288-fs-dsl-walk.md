# P-288 · `gokotlin.fs` walk and walkFiles over a path and an fs.FS (spec 08 §3)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-281, P-287 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#3-os--iofs--gokotlinfs |

## Goal
Directory walks with one visitor that returns null / skipDir / skipAll.

## Scope
- in: `walk(root) { entry -> }` and `FS.walk`, `walkFiles` (files only, B's simple form); the visitor returns `GoError?` (§7.3 #10)
- out: a walk builder (rejected)

## Acceptance criteria
- [ ] golden `fs_walk` in a temp tree (sorted, deterministic), skipDir and skipAll
- [ ] docs page section
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
genki has a hand-rolled recursive walk to replace.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: `walk(root) { path, entry -> }`, `FS.walk(root = ".") { .. }`, `walkFiles(root)` and `FS.walkFiles(root = ".")` in `stdlib/ext/fs/Fs.kt`, all `inline`; the visitor is `crossinline` and returns `GoError?`. Go's `err` is returned before the visitor is called (Q712: `entry` is never null; a missing root is thrown as `GoError`). Generated Go is the direct func literal of P-287 (`filepath.WalkDir(root, func(path string, entry fs.DirEntry, err error) (result error) {..})`), `return@walk skipDir` arrives as `fs.SkipDir`, `skipAll` as `fs.SkipAll`. No P-65 wrapper.
- Tests: golden `fs_walk` (temp tree from `withTempDir`/`mkdirAll`/`writeText`, `walk`, `walkFiles`, `FS.walk`/`FS.walkFiles` over `dirFS(dir)!!`, `skipDir`, `skipAll`, another error, missing root; relative paths only).
- Docs: `docs/dialect.md` "Files and lifetimes" walk rows and text. Docs site left to the sentinel (outline in the report).
- Deviations: none.
- Findings: Q718..3 in `docs/open-questions.md`.
- Verification: `goldenTest -Pcase=fs_walk`, `fs_dsl`, `go_func_type_error_result`, `:stdlib:checkStdlibExt`: pass.

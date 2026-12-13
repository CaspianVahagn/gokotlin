# P-308 · Small redundancies in the Go of the inlined DSLs (GK-116)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, v0.8.0-alpha) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md (expected Go, §x.3); P-291 |

## Goal
The three patterns read as hand-written Go.

## Scope
- in:
  1. spread into an inline `vararg`: `command(ctx, "git", *args.toTypedArray()) { }` gives `_t1 := slices.Clone(append([]string{}, args...))` then `exec.CommandContext(ctx, name, _t1...)` and a `name := "git"` temporary. Expected `exec.CommandContext(ctx, "git", args...)` (one copy at most: `toTypedArray` copies, the spread copies again; the inline parameter `name` is a constant and needs no local)
  2. `inheritEnv("K=V")` gives `all := rt.Ptr(append([]string{}, os.Environ()...)); *all = append(*all, _t2...); cmd.Env = *all` (golden `exec_dsl.go:63`). Expected `cmd.Env = append(os.Environ(), "K=V")`, by a simpler `inheritEnv` body in `stdlib/ext/exec/Exec.kt` or by the lowering
  3. `forEachRow` / `queryAll` / `queryFirstOrNull`: `rows.err()?.let { throw it }` (`stdlib/ext/sql/Sql.kt:27,41,56`) gives `_t1 := rt.WrapError(rows.Err()); if _t1 != nil { panic(_t1) }` (golden `sql_dsl.go`) where the other DSL calls use `rt.Check(rows.Err())`
- out: behaviour changes (each rewrite keeps the same copies where Kotlin semantics need them: a spread of an array the callee may keep)

## Acceptance criteria
- [ ] goldens `exec_dsl`, `sql_dsl` rewritten with the shorter Go; a case for the spread of `toTypedArray()` into an inline vararg
- [ ] no `rt.WrapError(...)` + `panic` pair left in the DSL goldens where `rt.Check` fits
- [ ] Definition of Done (CLAUDE.md) satisfied (item 3: no dead code from lowerings)

## Notes
Patterns 2 and 3 are visible in the current goldens; pattern 1 is from the genki report. Fix in the stdlib source first (cheapest), in the lowering only where the pattern is general.

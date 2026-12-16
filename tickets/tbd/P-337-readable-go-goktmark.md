# P-337 · Readable Go: `&&` with inline property calls, default lambda of an inline function, top-level `val` temporaries, `getOrPut` as statement, lazy init (MK-27..MK-32)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (lowerings, like P-320) |
| Spec | CLAUDE.md DoD 3 (readable output) |

## Goal
Five shapes from goktmark produce the Go a person would write.

## Scope
- in:
  - MK-27: `a && line[1] == '-'.b` (`inline val Char.b`) is lowered to `var _t bool; if a { _t = ... } else { _t = false }` although the inlined body folds to a constant; keep `a && b` when the inlined body is one expression.
  - MK-28: the default value of an inline function's lambda parameter (`configure: S.() -> Unit = {}`) becomes `block := func(...) {}; block(x)`: inline it like a lambda argument (empty → nothing).
  - MK-29: a top-level `val` passed to an inline function is copied to `_t1 :=`; treat it like a local `val`.
  - MK-30: `m.getOrPut(k) { v }` as a statement leaves `_ = m[k]`.
  - MK-31: `a ?: B().also { a = it }` → three temporaries; emit `s := a; if s == nil { s = B(); a = s }`.
  - MK-32: `opts.forEach { }` inside `apply { }` copies the parameter (`_t2 := opts`, 7 sites in goktmark); `for (o in opts)` ranges over `opts` directly.
  - MK-35 (added 2026-12-16 from goktmark GM-08, not started): `list.addAll(array)` (P-335) is a loop of single `append`s; emit `*l = append(*l, arr...)` (and `addAll(list)` the same).
  - a `mapOf(KindA to f, KindB to g, ...)` with many entries is one very long Go line (`gen/goktmark/renderer/html/Html.go`); one entry per line, as gofmt keeps a multi-line composite literal.
- out: —

## Acceptance criteria
- [ ] goldens per shape (new `readable_*` cases), `-PupdateGolden` diff reviewed: no other golden worse.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-337, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

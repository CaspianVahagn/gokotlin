# P-328 · Generated Go that does not compile or vet: shadowing `var n = n`, unused inline temporary, cross-package `protected` (MK-05, MK-12, MK-11)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (codegen) |
| Spec | docs/dialect.md (naming, visibility, inline functions) |

## Goal
Three source shapes that today give Go compile or vet errors produce valid Go.

## Scope
- in:
  - MK-05: a local that shadows a parameter, `fun f(n: Int) { var n = n; ... }`, is `n := n` ("no new variables"): rename the local (`n_1`) or emit `n := n` only where Go allows it.
  - MK-12: an `inline` call whose constant argument folds away every use of another argument leaves that argument's temporary unused ("declared and not used"); `indentPosition(bytes("a"), 0, 0)` in goktmark's history. Drop the temporary or `_ = t` only when it has side effects.
  - MK-11: a `protected` member is an unexported Go method, so a subclass in another package cannot call it (`go vet`: cannot refer to unexported method). Export protected members (D22) or report at the declaration.
- out: other naming clashes (P-336).

## Acceptance criteria
- [ ] goldens `local_shadows_parameter`, `inline_folded_argument_unused`, `protected_cross_package` (new), all `go vet` clean.
- [ ] Definition of Done (CLAUDE.md) satisfied; dialect.md visibility table updated for `protected`.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-328, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

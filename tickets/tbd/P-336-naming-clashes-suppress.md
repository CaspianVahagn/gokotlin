# P-336 · Naming: constructor vs `newX` function, property vs function of the same name, `writeByte` vs vet stdmethods, `@Suppress` targets (MK-07, MK-20, MK-06, MK-21, Q795)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | scout (naming / diagnostics) |
| Spec | plan §3.2 (Go naming, overload mangling), D22 |

## Goal
Common Kotlin naming patterns get readable Go names without `@GoName` or renames.

## Scope
- in:
  - MK-07: the exported constructor `NewX` clashes with a function `newX(..)` (and a function named like a class: `markdown` / `Markdown`): warning "name all but one with @GoName". Pick a deterministic rule (function keeps `NewX`, constructor `NewX_` ?) or improve the message.
  - MK-20: `var index` + `fun index()` → `Index` and `Index_2`; upstream Go has field `index` (unexported) and method `Index()`: an unexported backing field for a property whose getter name clashes.
  - MK-06: a method `writeByte(Byte)` → `WriteByte(int8)` trips `go vet` stdmethods: mangle or warn at the declaration.
  - Q795: a local function and a value (parameter, `val`) of the same Kotlin name get the same Go name (`w := func()` in the scope of parameter `w`): rename (`w_1`); check `ReturnableBlocks.declares` for local functions afterwards (P-339 note).
  - MK-21: `@Suppress` on a value parameter or local is rejected ("Applicable targets: file, class, function"): accept Kotlin's targets.
  - (added 2026-12-16 from goktmark GM-08) `gokt test` and `gokt build` give different `gen/` for main code: a test file's `fun bytes` makes the import of Go `bytes` `bytes2 "bytes"` in 10 main files under `gokt test` only. Import aliases of a main file must not depend on test sources.
- out: —

## Acceptance criteria
- [ ] goldens per item (new or extended `naming_*`); `go vet` clean.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-336, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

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
- [x] goldens per item (new or extended `naming_*`); `go vet` clean.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-336, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note (2026-12-16)

Done, all six items. Rules in `docs/dialect.md` (Names), amendment in ADR-0047, CHANGELOG `Unreleased`.

- MK-07: in an exported-name group of one source function and constructors only (`fun newNode()`, the constructor of `Node`), the function keeps `NewNode`, the constructor is `NewNode_1` (`GoNames.resolve`). Two functions, or a type against a function (`class Markdown`, `fun markdown()`), are unchanged (the type keeps the name, the warning names `@GoName`).
- MK-20: the field of a property of a private class that shares its exported name with a function of the class is unexported (`index`), the method stays `Index()` (`nameMembers`, `hiddenClass`). A public class keeps the old rule (the field is API); `internal var attribute` beside `fun attribute()` in a public class of a multi-package project is therefore still `Attribute_2` (Q839).
- MK-06: `GoNameRules.breaksStdMethod` mirrors vet's stdmethods (read from `cmd/vendor/.../stdmethods.go`): `WriteByte_Byte`, `ReadByte_None`, ...; `peek()` stays `Peek()` (vet skips it, an earlier version of the check mangled it: golden `object_self_init`).
- Q795: `nameLocals` maps a local function that shares a raw name with a value of the body on its own key, `w_1`; `ScopeClashes` skips function-versus-value pairs. `ReturnableBlocks.declares` needs no change.
- MK-21: stdlib `Suppress` targets extended and `AnnotationTarget` completed. `EXPRESSION` / `TYPE` / `TYPEALIAS` make every compile fail silently (Q838).
- `gokt test` vs `gokt build`: a test source's package-level name that equals an import qualifier of main code is escaped in the test file (`bytes_`); a main file's import reservations and local names ignore names that only tests declare (`GoNaming.packageNamesFor`, main-only Go qualifiers). `TestSourcesIndependenceTest` compares the `.go` of main files with and without test sources. Not covered: the `err` / `result` / `ok` temporaries in IrToGo still look at all package-level names (a test declaring a top-level `err` still renames them in main code).

Verification: `goldenTest -Pcase=naming_clashes`; `:compiler:backend:test :compiler:frontend-bridge:test`; `:compiler:driver:test` (NestedClassesLeakTest, TestSourcesIndependenceTest, ExpressionLoweringTest, ExportNamingTest); `launcherSync` (no diff in `gokt/`); full `goldenTest`.

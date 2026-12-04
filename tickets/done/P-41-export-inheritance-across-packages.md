# P-41 · Export 5: open classes, default-body interfaces across packages (Q174)

| Field | Value |
|---|---|
| Stage / WP | S6.5 (plan), S8-02 limit |
| Depends on | P-37, ADR-0030 decision #8 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (decision #8), ADR-0002, ADR-0017, docs/open-questions.md (Q174 Q283) |

## Goal
A class may extend an open class, or implement an interface with default bodies, of another Kotlin package, and a Go consumer can no longer fall into the silent nil dereference of an embedded `XBase`.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 8 | Extension across packages / from Go | A lift Q174 by exporting `InitX`, the self setter and default functions in multi-package mode, Go subclassing possible but unsupported; B the same and Go subclassing supported; C no extension across Go packages, close the trap only | A |

## Scope
- in: multi-package mode exports the unexported pieces of ADR-0002 (`initAnimal` -> `InitAnimal`, `<interface>_<method>` default functions, the `self` link) and lifts the `extends or implements X of another Kotlin package` diagnostic; single-package output unchanged (goldens); the exported pieces are marked "protected" for P-43; the nil dereference of an embedded base that was not initialised gives a diagnostic panic (`rt` message naming the class), not a nil dereference; if option B: documented recipe tested in Go.
- out: companion objects that extend a class (still unsupported), sealed hierarchies across packages (Kotlin forbids outside the module).

## Deliverables
- `compiler/backend/.../codegen/{GoNames,ClassCodegen}.kt` (export in multi-package mode), the diagnostic removal.
- `tests/golden/export_inherit` (multi-file case, two packages: subclass + default-body interface, `.go`, `.out`), `tests/interop/export_inherit` (Go test: calls through the interface value; with option B also a Go subclass).
- `docs/dialect.md`: S8-02 limit sentence replaced; Q174 and Q283 resolved.

## Acceptance criteria
- [x] `zoo.Cat : shapes.Animal` and `zoo.Robot : shapes.Named` (default body) compile and run, virtual calls reach the override.
- [x] Single-package goldens byte-identical.
- [x] An embedded, uninitialised `AnimalBase` fails with a message that names the class (test in Go).
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Spike: `/tmp/p01` showed both the S8-02 diagnostic and the nil trap.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-04
- Summary: the diagnostic `extends or implements X of another Kotlin package` is gone. In a project with several Kotlin packages (`GoNaming.exportInternal`) an exported open class exports `InitX` (was `initX`) and the new `SetXSelf(x *XBase, self X)`, an exported interface exports its default bodies as `X_Method(self)` (was `x_method`); `GoNaming.protectedExports` lists them (like `internalExports` for P-43's `// protected`). `ClassCodegen`: the embedded field is named unqualified (`c.AnimalBase`) while its type is qualified (`shapes.AnimalBase`), the delegation to a base of another package calls `shapes.InitAnimal(&c.AnimalBase, ...)`, and the link of a base of another package is `shapes.SetAnimalSelf(&c.AnimalBase, c)`; the forwarders of default bodies call `shapes.Named_Greet(r)`. The nil trap: in a multi-package project or a `--export-check` build (`GoNaming.guardsSelf`) every read of `self` is the unexported `selfOrPanic()`, which panics with `rt.UninitializedBase(class, base, setter)` (new `rt/uninitialized.go`, an `IllegalStateException` naming the class, the struct and the setter). A plain single-package `gokt build` is unchanged (bare `a.self`), so the single-package goldens are byte-identical (the only golden that changed is the new export_types). Golden runner: a `<name>.packages` marker compiles a directory case as a multi-package project (`goldencase/<path>`, the package of the file with `fun main` is the program; `go vet ./...`; `gofmt -l` with paths relative to the case); documented in `docs/spec/07`.
- Tests: golden `export_inherit` (`Shapes.kt`, `Zoo.kt`, `Main.kt`: Cat, a two-level Pet / Kitten chain across packages, Robot / Polite with default bodies, a `Fox` in the program package, `.out`); interop `export_inherit` (Go test: calls through the interface value, two open levels in two packages, default bodies, a Go type implementing `Named` with `Named_Greet`, the Go subclass recipe, the uninitialised base panicking with `Animal` / `AnimalBase` / `SetAnimalSelf` in the message); `rt/uninitialized_test.go`; `CliTest` now builds the case that used to be the diagnostic and checks `lib.SetBaseSelf(&s.BaseBase, s)` / `lib.InitBase(&s.BaseBase)`.
- Deviations: decision #8 A as recommended (Go subclassing possible, documented unsupported, tested only as a recipe). The guard is on in multi-package and `--export-check` builds only: a single-package library that is built without `--export-check` still has the nil dereference of an unlinked base (the price of unchanged single-package goldens; `gokt export` / `api-dump`, P-43 / P-44, build in export mode). The setter is a package function (`SetAnimalSelf(&c.AnimalBase, c)`) like `InitAnimal`, not a method, so it needs no embedded-method name and is qualified like any other cross-package name. `gofmtList` / `vet` of the golden runner now take paths below the case directory.
- Open questions: Q174 and Q283 resolved.
- Docs: `docs/dialect.md` (the S8-02 limit sentence replaced; "Export to Go: Open classes and default bodies across packages"), `docs/spec/07-test-harness-and-cli.md` (`.packages`).
- Verification (2026-12-04): `./gradlew check e2eTest` BUILD SUCCESSFUL (build + unit tests incl. CliTest, goldenTest 302 passed, interopTest 5 passed incl. `export_types` and `export_inherit` with the determinism check, launcherCheck, e2eTest 8 passed); rt `gofmt -l`, `go vet ./...`, `go test ./...` clean.

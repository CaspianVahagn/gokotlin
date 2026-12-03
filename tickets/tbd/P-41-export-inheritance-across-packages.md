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
- [ ] `zoo.Cat : shapes.Animal` and `zoo.Robot : shapes.Named` (default body) compile and run, virtual calls reach the override.
- [ ] Single-package goldens byte-identical.
- [ ] An embedded, uninitialised `AnimalBase` fails with a message that names the class (test in Go).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Spike: `/tmp/p01` showed both the S8-02 diagnostic and the nil trap.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

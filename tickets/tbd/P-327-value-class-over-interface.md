# P-327 · A value class over an interface compiles to Go that does not build (MK-26)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (value class codegen) |
| Spec | docs/dialect.md#value-classes-s3-14 |

## Goal
`value class Html(val w: BufWriter)` with members, where `BufWriter` is an interface, is erased to the interface value (or reported with a diagnostic) instead of `type Html BufWriter` with methods (Go: "invalid receiver type").

## Scope
- in: value classes whose property is an interface (Kotlin interface of the program, a Go interface stub); construction (`NewHtml(w)` → `w`), property read (`h.w` → `h`), members (receiver = the interface value, as top-level functions), use as receiver of inline lambdas (the DSL case of goktmark GM-02).
- out: value classes over classes / nullable types (already documented as not compiling: decide here whether to report them with a diagnostic too, per the CLAUDE.md rule "never silently wrong Go").

## Acceptance criteria
- [ ] golden `value_class_over_interface` (new): members, a receiver lambda `w.html { +"x" }`, generated Go is plain writes on the interface value, no wrapper.
- [ ] every value class shape that cannot compile is a `GoktDiagnostic` at the declaration, not invalid Go (golden `value_class_unsupported_property` extended).
- [ ] docs/dialect.md value classes section updated; Definition of Done satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-327, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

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
- [x] golden `value_class_over_interface` (new): members, a receiver lambda `w.html { +"x" }`, generated Go is plain writes on the interface value, no wrapper.
- [x] every value class shape that cannot compile is a `GoktDiagnostic` at the declaration, not invalid Go (golden `value_class_unsupported_property` extended). (no such golden exists: new golden `value_class_unsupported_shapes`; the shapes over an interface / class / nullable type compile now instead of being reported)
- [x] docs/dialect.md value classes section updated; Definition of Done satisfied. (docs site edits listed for the sentinel; full gate by the sentinel)

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-327, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note
- Date: 2026-12-15
- Summary: Go has no methods on a defined type whose underlying type is an interface or a pointer, so `type Html BufWriter` could never work, and erasing `Html` to the interface would lose `is Html`, `toString`, the interfaces the class implements and the box of `Html?`. A value class whose property's Go type is not on an allow-list of method-capable underlying types (Go scalar, slice, map, array, func, chan, enum, value class, named non-pointer Go type; `TypeMapper.isStructValueClass`) is now a struct of one field, `type Html struct { w_ BufWriter }` (field = the existing accessor field name), with the same value receivers: constructor `Html{w_: w}`, getter and in-class reads `h.w_`, box `*Html`, generated `String` / `HashCode` / `Equals` unchanged in shape. This covers an interface or open class of the program, `Any`, a class (`*Tag`), an exception, a Go interface or struct pointer, and nullable types (`*string`). The "no wrapper" of the DSL comes from a new lowering `ValueClassTemporaries` (after `DefaultArgsLowering`): a compiler temporary initialised with the primary constructor of a value class whose constructor only stores its parameter, and read only through the property, is replaced by the argument (a `val` / parameter, not hidden by a declaration of the same name in the block, also through the inliner's alias temporaries) or, for any other expression but a value read, keeps that expression as a temporary of the property's type. So `w.html { tag("sup") { tag("a") { +"#fn:"; +index } } }` is `w.WriteString("<sup>")` ... `w.WriteString("</sup>")`. `==` of a value class whose Go `==` is not Kotlin's `equals` (the struct form; a value class over a list / map / set, which was Go that does not compile) is the generated `a.Equals(b)`; nullable ones use the new `rt.EqPtrEquals` / `rt.EqValEquals` (`rt/null.go`, table test in `rt/null_test.go`).
- Deviations from ticket/spec (+ ADR link): not the erasure the brief preferred, a one-field struct (no ADR: dialect.md documents it; the representation of every value class that compiled before is unchanged). The `value_class_unsupported_property` golden named in the criteria does not exist; the shapes still reported (generic, secondary constructor) are pinned by the new golden `value_class_unsupported_shapes`, the multi-field one stays in `value_class_unsupported`; a value class over a function type was already a diagnostic at the declaration (no `toString` / `hashCode` / `==` of a func). `gokt build` only writes Go; the golden runner's `go vet` stage is what caught MK-26 (vet failed with "invalid receiver type"), no change there. The goktmark side (README row MK-26, the DSL) is not touched here (another project): see the Notes.
- Findings / open questions: Q578 closed (moved to close_questions.md, resolved). Added `Q794`: pre-existing, silently wrong, a local in a receiver lambda that has the receiver's name hides the receiver (`w.apply { val w = Out("inner"); write("x") }` writes to the local) in `ExpressionToStatementLowering.inlineCopies`.
- Verification: `./gradlew goldenTest -Pcase=value_class_over_interface` PASS (new; output checked by hand against Kotlin semantics), `-Pcase=value_class_unsupported_shapes` PASS (new); 48 related cases PASS one by one (every `*value*` case and every case with a `value class`, the DSL / receiver / scope-function / builder cases: `value_class`, `value_class_require`, `value_class_unsupported`, `nullable_value_class_into_iface`, `type_param_nonscalar_box_into_iface`, `type_param_into_iface`, `map_data_class_keys`, `reified_zero_value_class`, `vararg_spread_widen`, `dsl_builder`, `http_dsl`, `json_dsl`, `sql_dsl`, `scope_fns*`, `readable_receiver_names`, ...); `./gradlew :compiler:backend:test` PASS; `(cd rt && go vet ./... && go test ./...)` PASS. Full gate left to the sentinel.

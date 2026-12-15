# P-334 · Interop and typing gaps: `write` on a Kotlin interface extending `io.Writer`, cast to a generic collection, function types with named parameters (MK-08, MK-19, MK-13)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (frontend / interop) |
| Spec | docs/dialect.md#calling-go-s5-07, S3-08 (casts) |

## Goal
Three Kotlin forms goktmark needed compile.

## Scope
- in:
  - MK-08: `w.write(p)` on `interface BufWriter : go.io.Writer` is "unsupported: call of write: no Go method"; through `val w: Writer = bw` it works.
  - MK-19: `pc.get(key) as ArrayList<X>` (from `Any?`) is unsupported (S3-08); a cast to a generic collection, unchecked as in Kotlin, to the Go instantiation.
  - MK-13: a lambda for a function type with named parameters (`typealias D = (next: X) -> X`) fails: "Type annotation class 'kotlin.ParameterName' of the inferred type is inaccessible".
- out: —

## Acceptance criteria
- [ ] goldens `iface_extends_go_writer`, `cast_generic_collection`, `named_param_function_type` (new).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-334, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

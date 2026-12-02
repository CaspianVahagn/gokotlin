# P-11 · Go interop gaps (phase 1: the limits a gin / net/http program hits)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC; refined 2026-12-02 |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/open-questions.md Q145 Q152 Q161 Q163 Q165 Q166 Q168 Q186; docs/adr/0009, 0013; docs/dialect.md "Go interop" |

## Goal
Named Go types keep their methods when Kotlin builds the value, Go interfaces extend each other across packages, and the small interop rough edges become correct Go or a diagnostic.

## Scope
- in: Q186 a Kotlin-built value of an aliased named Go map/slice/func type (`gin.H`) is converted to the named type where it meets a Go parameter/field of that type (`gin.H(m)`), so `c.XML(200, h)` and custom `MarshalJSON` work
- in: Q168 interface-to-interface `implements` across bound packages (gokt-bind / StubGenerator): `fprintf(w, ...)` with `http.ResponseWriter`
- in: Q145 `use` on a Go `io.Closer`
- in: Q152 `ptr(p.field)`, `ptr(xs[i])`
- in: Q161 Go package qualifiers of the program's imports reserved against locals
- in: Q163 pointer-receiver method of a named non-struct Go type on a non-variable receiver (temporary)
- in: Q165 a missing member of an `external interface` reported with `.kt:line:col`, also through an inherited member
- in: Q166 a Go `runtime.Error` inside a member called from Go becomes a Kotlin exception in the recover wrapper
- out: Go generics, multi-result / nested conversions, transitive packages, nilability annotations, `error` value identity, open classes implementing Go interfaces (Q156 Q157 Q158 Q159 Q160 Q162 Q164) -> P-19

## Acceptance criteria
- [ ] the e2e `gin_sqlite` serves one route with `c.XML(...)` of a Kotlin-built `gin.H` and `app_test.go` checks it (Q186)
- [ ] the e2e `http_server` uses `fprintf(w, ...)` (Q168)
- [ ] golden / interop cases: `use_go_closer`, `ptr_field_index`, `go_qualifier_shadow`, `go_ptr_receiver_temp`, `go_runtime_error_recover`, Q165 diagnostic case
- [ ] Q145 Q152 Q161 Q163 Q165 Q166 Q168 Q186 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result

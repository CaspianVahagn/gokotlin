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
- [x] the e2e `gin_sqlite` serves one route with `c.XML(...)` of a Kotlin-built `gin.H` and `app_test.go` checks it (Q186)
- [x] the e2e `http_server` uses `fprintf(w, ...)` (Q168)
- [x] golden / interop cases: `use_go_closer`, `ptr_field_index`, `go_qualifier_shadow`, `go_ptr_receiver_temp`, `go_runtime_error_recover`, Q165 diagnostic case
- [x] Q145 Q152 Q161 Q163 Q165 Q166 Q168 Q186 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary:
  - Q186: the stub writes `typealias H = @gokotlin.GoNamedType(name, pkg) Map<String, Any?>` (a type annotation survives into the IR, the IR has no typealias abbreviation); `GoCalls.aliasConverted` writes `gin.H(h)` where such a value meets a Go parameter of another type. e2e `gin_sqlite`: `GET /todos/:id/xml` answers `c.xml(200, summary)`, `TestXMLOfKotlinBuiltH`.
  - Q168: `bind/internal/walk/implements.go` records `implements` for interface types (strictly fewer methods); `GoBindings` binds the standard packages of those interfaces (one round); `BindingCache.DATA_REVISION` joins the cache key; the stub has `ResponseWriter : go.io.Writer`. e2e `http_server` uses `fprintf(w, ...)`.
  - Q145: the stub generator writes an inline `use` extension for every type with `Close() error` (`PackageStub.closer`); golden `use_go_closer`.
  - Q152: `ptr(p.field)` / `ptr(xs[i])` (`IrToGo.isFieldRead` / `isElementRead`); golden `ptr_field_index`, `interop_unsupported` (map element, computed property).
  - Q161: `GoNaming(goQualifiers)` from the Go packages that calls, constructors and types name (`IrToGo.goQualifiers`); golden `go_qualifier_shadow`.
  - Q163: `GoPointerReceiverLowering` (before `IntrinsicLowering`); golden `go_ptr_receiver_temp` (`slog.Level.UnmarshalText`).
  - Q165: `ClassCodegen.implementsGoInterfaces` reports `error: unsupported: ...` at `.kt:line:col`, also for a member inherited from a Kotlin superclass; golden `go_iface_missing` (.err updated), `go_iface_inherited`.
  - Q166: `rt.caught` converts a `runtime.Error` with `ToThrowable`; `TestTryConvertsRuntimeErrors`, golden `go_runtime_error_recover`.
- Deviations from ticket/spec (+ ADR link): [ADR-0018](../../docs/adr/0018-go-named-type-aliases-and-interface-supertypes.md) (amends ADR-0013 item 3). The Q165 `abstract` marker on the stub members was not needed. Q186 converts by the declared type, not at every construction (Q201).
- Findings / open questions added to docs/open-questions.md: Q201 (conversion by declared type), Q202 (stdlib compile errors are silent), Q203 (`println(xs)` of a private MutableList, pre-existing), Q204 (binding cache key without a `gokt-bind` version). Q145 Q152 Q161 Q163 Q165 Q166 Q168 Q186 dispositioned.
- Verification: see the scout report of the session; `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache`, `(cd rt && go vet ./... && go test ./...)`, `(cd bind && go vet ./... && go test ./...)`, `(cd tests/e2e/gin_sqlite && GOWORK=off go vet ./...)`.

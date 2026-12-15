# P-315 · Kotlin implementations of Go interfaces may return nil; `io.Discard` and `net.Listener.Addr()` non-null (RW-03, RW-16)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword findings RW-03, RW-16, from P-313) |
| Depends on | — |
| Route | major (binding nullability rule, stubgen) |
| Spec | ADR-0048 (rule 0, `bind.nonNull`), P-160, docs/dialect.md#go-binding-stubs-s5-04 |

## Goal
A Kotlin class implementing a Go interface can return the nil that Go uses for "absent", and two values that are never nil no longer need `!!`.

## Problem
RW-03: `jwt.Claims.GetExpirationTime()` is `(*NumericDate, error)`. Rule 0 of ADR-0048 binds an interface method's result non-null (good for calls), so an implementation cannot return `null`:
```kotlin
override fun getExpirationTime(): NumericDate = NumericDate()   // zero time = expired in 1970; null is a type error
```
A token without `exp` is rejected; the Go original accepts it.

RW-16: `go.io.discard` and `listener.addr()` are nullable (`jsonLogger(discard!!)`, `splitHostPort(listener.addr()!!.toString())`); like `os.Stdout` they are never nil.

## Scope
- in: decide and implement one of (a) the result of an interface method is nullable for implementers while calls keep the non-null view (e.g. the stub's abstract method returns `T?` and call sites through the interface get a non-null check, or a separate mechanism), (b) a `bind.nullable` list for named methods (with `jwt.Claims.Get*` as the first entries is NOT acceptable as a built-in: a user knob only). Prefer (a) if it can be done without making every call site nullable; record the decision in an ADR-0048 amendment.
- in: add `io.Discard` and `net.Listener.Addr` (and `net.Conn.LocalAddr/RemoteAddr` if the same reasoning holds) to the built-in non-null list.
- out: RW-02 (P-314), RW-15 redundant `rt.NonNil` (P-320).

## Deliverables
- binding/stubgen change, ADR-0048 amendment (P-315)
- golden case with a Go interface `type Claims interface { Exp() (*Date, error) }` implemented in Kotlin returning `null`, consumed by Go code that checks `== nil`
- golden or stub test for the non-null list entries
- docs/dialect.md + docs site (`interop/calling-go.mdx` nullability section)

## Acceptance criteria
- [x] `override fun getExpirationTime(): NumericDate? = null` compiles and Go sees `(nil, nil)`
- [x] calling the interface method from Kotlin still yields what ADR-0048 promises (state the rule in the ADR)
- [x] `jsonLogger(discard)` and `listener.addr().toString()` compile without `!!`
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: text handed to the sentinel)

## Completion note (2026-12-15)
- Summary: option (a), decided in the ADR-0048 amendment (P-315).
  - Frontend (`compiler/frontend-bridge/.../NilableResultOverride.kt`, wired into `Session.isDropped`): the stubs keep `T` on the interface member, so a call through the interface stays non-null and checked (`rt.NonNil(rt.Must(c.GetExpirationTime()), "claims.Claims.GetExpirationTime")`); Kotlin's `RETURN_TYPE_MISMATCH_ON_OVERRIDE` is dropped exactly when the overridden member is a Go interface stub method (`@GoName(recv = "interface")`) with `nonNull` positions and the override's type is a subtype of the stub's type with those positions nullable (`T?`; the checked arguments of a `Pair` / `Triple`). Other mismatches stay errors, as does a type holding `Nothing?` (`= null` without a type: the backend has no Go type for it). The backend needed no change: the Go method of the class returns the member's value (`*T` either way), so Go gets `(nil, nil)`.
  - Stubs (`launcher/src/main/kotlin/StubGen.kt`; `gokt/StubGen.go` regenerated): `bind.nonNull` takes interface methods (the refusal is gone); the members of bound types that implement a listed interface method are listed too (`listedSupers`, any supertype); built-in `io.Discard`, `net.Listener.Addr`. `net.Conn.LocalAddr` / `RemoteAddr` are not listed: their doc says "if known" and an unconnected `UDPConn` has no remote address.
- Tests: `NilableResultOverrideTest` (new, 3 cases), `StubGeneratorTest` "P-315 ..." (new) and the P-160 warning case (an interface method now warns "has no result that can be nil"), golden `go_iface_nil_result` (new), e2e `go_iface_nil_claims` (new: local Go module of jwt's `Claims` shape whose validator tests `== nil`, a listed two-value interface method via `gokt.yaml`). Goldens `go_func_type_error_result`, `http_dsl_server` updated: `io.Discard` is read through `rt.NonNil` (P-320 removes such checks).
- Docs: ADR-0048 amendment (P-315), ADR-0001 internals row, `docs/dialect.md` (rule 0: new item, built-in list, interface methods listable), `docs/ide.md` (the IDE marks the nullable override red), CHANGELOG Unreleased / New, Q689 annotated. Docs site left to the sentinel (text in the major report).
- Deviations: `net.Conn.LocalAddr` / `RemoteAddr` not added (the reasoning does not hold, see above). The deliverable "golden case ... consumed by Go code that checks `== nil`" is split: the golden uses `net/http.RoundTripper` (stdlib `http.Client` checks the nil itself), the local `Claims` package is the e2e case (goldens bind the standard library only).
- Findings: Q784 (IntelliJ marks the nullable override red; K2 cannot suppress it; a plugin highlight filter would).
- Verification: see the major report (frontend, stub generator, goldens, e2e, launcher sync check).

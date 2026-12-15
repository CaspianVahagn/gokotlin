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
- [ ] `override fun getExpirationTime(): NumericDate? = null` compiles and Go sees `(nil, nil)`
- [ ] calling the interface method from Kotlin still yields what ADR-0048 promises (state the rule in the ADR)
- [ ] `jsonLogger(discard)` and `listener.addr().toString()` compile without `!!`
- [ ] Definition of Done (CLAUDE.md) satisfied

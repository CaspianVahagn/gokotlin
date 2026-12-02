# 0018 · Named Go types behind typealiases keep their type at the Go boundary; Go interfaces extend each other across packages

## Status

Accepted (P-11, phase 1). Amends ADR-0013 item 3.

## Date

2026-12-02

## Context

ADR-0013 made a plain named Go map / slice / func type (`gin.H`, `gin.HandlerFunc`) a Kotlin typealias and accepted that a Kotlin-built value is a plain `map[string]any` at run time, so the Go-side hooks (`gin.H.MarshalXML`, a custom `MarshalJSON`) are not found (Q186). The IR of Kotlin 2.4 has no typealias abbreviation (`IrSimpleType.abbreviation` is gone), so the compiler cannot tell `H` from `Map<String, Any?>` after the frontend. Q168: `http.ResponseWriter` is an `io.Writer` in Go, but the stub did not say so (`gokt-bind` recorded `implements` for concrete types only), so `fprintf(w, ...)` did not type check.

## Decision

1. **`@gokotlin.GoNamedType(name, pkg)`** (a type annotation, `stdlib/src/gokotlin/GoName.kt`) is written by the stub generator on the expansion of such an alias: `typealias H = @gokotlin.GoNamedType(name = "H", pkg = "github.com/gin-gonic/gin") Map<String, Any?>`. Kotlin keeps a type annotation on the expanded type, and fir2ir copies it to the `IrType`, so it survives where the abbreviation does not. Where a Kotlin value whose declared type carries it is passed to a Go parameter that is not the alias (an `any`), `GoCalls` writes the Go conversion `gin.H(h)` (`aliasConverted`). A conversion of a map, slice or func to a named type with the same underlying type is free in Go and keeps the value. The dropped hook methods are still not callable from Kotlin; the stub comment says that the compiler converts instead.
2. The conversion is made for the *declared* type: `val h: H = mapOf(...); c.xml(200, h)` is converted, `c.xml(200, mapOf(...))` and an `H` stored inside another collection are not. Documented in `docs/dialect.md`.
3. **`gokt-bind` records `implements` for interface types** (the interfaces in scope with strictly fewer methods that the interface includes; the interface itself and an equal method set are left out). The stub generator already wrote them as Kotlin supertypes; `GoBindings` binds the standard packages of such interfaces in addition to the imported ones (one round), so `ResponseWriter : go.io.Writer` has the real `io.Writer` interface and not an opaque class. The binding cache key now carries `BindingCache.DATA_REVISION`, bumped when `gokt-bind` records more (it was only keyed by the Go toolchain, `go.mod` and the schema).
4. **`use` of a Go value with `Close() error`**: the stub of the package of every type that has such a method has `inline fun <GoRes : T?, GoOut> GoRes.use(...)`, the body of `kotlin.use` with the stub's `close()` (which throws the `GoError`). It is per type, so no relation of the type to `Closeable` is needed (a Go `Close() error` is not the `rt.Closeable` that has no result).

## Consequences

Golden cases `use_go_closer`, `go_qualifier_shadow`, `go_ptr_receiver_temp`, `go_runtime_error_recover`, `go_iface_inherited`, `ptr_field_index`; e2e `gin_sqlite` (`c.XML` of a Kotlin-built `gin.H`), `http_server` (`fprintf(w, ...)`). The bound package set of a project can grow by the packages of implemented interfaces (`io` for `net/http`), which only adds stubs. The user imports the `use` of a type with the package of the type (`import go.os.*` or `import go.os.use`).

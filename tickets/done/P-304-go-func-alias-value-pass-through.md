# P-304 · Regression of P-287: a Go value of an aliased func type cannot go back to Go (`client.New(client.WithHostFromEnv())`) (GK-112)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, v0.8.0-alpha) |
| Depends on | — |
| Route | major |
| Spec | ADR-0038 (amendment P-287), docs/spec/06-go-interop.md; P-287, P-65 |

## Goal
`new(withHostFromEnv(), withAPIVersionNegotiation())` of moby's `client` compiles again to `client.New(client.WithHostFromEnv(), client.WithAPIVersionNegotiation())`: a value of a Go func type that Go made goes back unchanged.

## Scope
- in: the stub rule of P-287 (`launcher/src/main/kotlin/StubGen.kt` `isAliasable`, `StubTypes.kt` `TypeMapper.funcAliasConv`) made moby's `type Opt func(*clientConfig) error` a `typealias Opt = (clientConfig) -> GoError?`. Since then every value of it is treated as a Kotlin function value that needs the P-65 wrapper, and the wrapper cannot name the unexported `*clientConfig` either: `GoCalls.kt:658` reports `unsupported: call of the Go New: a function value of this type has no conversion to Go yet`. Same for one argument, a local `val a: Opt = withHostFromEnv(); new(a)`, `newClientWithOpts`, and a spread (`unsupported: a spread argument mixed with others ...`).
- in: fix both sides, decided in the ADR-0038 amendment:
  1. a func type whose signature names an **unexported** type stays a `@GoNamedType` class (no alias): no Kotlin lambda can be written for it outside its package anyway, and Go values of it pass through as opaque values (the v0.7.1 behaviour);
  2. for an aliased func type (exported signature, e.g. `fs.WalkDirFunc`): a value whose Go origin is known (result of a Go call, a Go field, a Go parameter of the alias, a local or `vararg` element initialised from one) passes through unchanged, no wrapper; only a Kotlin lambda or function reference is converted.
- out: func types with several results (P-287 scope).

## Acceptance criteria
- [x] repro (scratch module, `/tmp/gk112`): `type Opt func(*clientConfig) error`, `WithHost(h) Opt`, `New(opts ...Opt)`; `new(withHost("h1"), withDefault())`, through a `val`, and as a spread of a `List<Opt>` compile and run; Go is `optlib.New(optlib.WithHost("h1"), optlib.WithDefault())`
- [x] golden for case 2 with a stdlib alias: a `fs.WalkDirFunc` obtained from Go (or a Go field of it) passed to `fs.WalkDir` without a wrapper
- [x] launcher `StubGeneratorTest`: a func type with an unexported parameter type is a class, not an alias; `go_func_type_error_result` unchanged
- [x] genki: `openDocker` (`DockerRunner.kt`, GK-112 site) can use `new(withHostFromEnv(), withAPIVersionNegotiation())` (checked in a scratch project with moby `client` if genki is not at hand)
- [x] `docs/dialect.md` (alias rule of func types), CHANGELOG entry as a regression fix
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Reproduced on v0.8.0-alpha 2026-12-13 with a local module (`/tmp/gk112/optlib`, `replace` in `go.mod`). Severity major: genki rejects `DOCKER_HOST` until this is fixed (D15 workaround).

## Completion note (2026-12-13)
- Summary: both sides, decided in the ADR-0038 amendment (P-304).
  - Stub (`launcher/src/main/kotlin/StubTypes.kt`): `TypeMapper.funcAliasConv` gives no alias for a func type whose signature names an unexported Go type anywhere (`namesUnexported`: parameters, results, through pointers / slices / maps / type arguments / func, struct and interface literals). `type Opt func(*clientConfig) error` is the class of v0.7.1 again (`@GoName(..., recv = "value") class Opt` with `invoke`), its positions carry no `fn:` conversion, Go's values pass through opaque: `client.New(rt.NonNil(client.WithHostFromEnv(), ...), rt.NonNil(client.WithAPIVersionNegotiation(), ...))`, through a `val`, and as a spread (`append([]client.Opt{}, opts...)...`). `gokt/StubTypes.go` regenerated.
  - Backend (`GoCalls.goMade`, `goFuncProducer`, `goFuncLocalsOf`, `call(..., raw = true)`; `IrToGo` `goFuncLocals`, `variable`, the `IrGetValue` read; `ClassHost.preset` / `goFuncLocal`): for a func type that keeps the `fn:` conversion (an alias with an exported signature, or an unnamed field type such as `CheckRedirect` / `DialContext`), a value whose producer is a Go call or a Go field / variable read with the same `fn:` token and the same Kotlin function type goes to a Go parameter, a `vararg` element or a Go field as it is, without the reader of P-76 and the wrapper of P-65. A `val` initialised by such a call whose every read goes back to Go that way (none in a local class) holds Go's value (`dial := base.DialContext`); any other read keeps Kotlin's function value. A lambda as a `vararg` element of such a type is now Go's func literal (P-287) or wrapped, where it was reported before (the element's Kotlin type was not passed). A spread of a Kotlin array of such function values is reported with a message that says to pass them one by one.
- Tests: golden `go_func_pass_through` (new; `CheckRedirect` read from one client and written into another, `DialContext` of `http.DefaultTransport` directly and through a `val`, a `val` that Kotlin also calls keeps the conversion), e2e `go_func_options` (new; a local Go module with an unexported-config option class: direct, `val`, spread; an exported-config alias: direct, `val`, a lambda element, a function value, a failing option, a Go field written from another Go field, a `val` that Kotlin calls), `StubGeneratorTest` P-304 case. `go_func_type_error_result` unchanged.
- Docs: ADR-0038 amendment (P-304), `docs/dialect.md` (alias rule of func types, *Writing slice and function fields*), CHANGELOG Unreleased / Fixed. Docs site left to the sentinel (outline in the major report).
- Deviations: the stdlib has no Go producer of `fs.WalkDirFunc` / `filepath.WalkFunc` (no function returns one, no field holds one), so the golden of case 2 uses Go fields of unnamed func types with an `error` (`http.Client.CheckRedirect`, `http.Transport.DialContext`); a named alias obtained from Go is in the e2e case `go_func_options`. The functional options keep the non-null check of P-160 (`rt.NonNil(client.WithHostFromEnv(), "client.WithHostFromEnv")`), so the Go is `client.New(rt.NonNil(...), rt.NonNil(...))`, not the bare form the Goal quotes. genki was not at hand: checked with a scratch project on moby `client` v0.6.3 (`new(withHostFromEnv(), withAPIVersionNegotiation())`, a `val`, a spread; `DOCKER_HOST=tcp://h1:2375` prints it three times).
- Findings: Q761 (two named func types of one signature: Go build error), Q762 (a Go func value that reaches Kotlin as a parameter is converted twice).
- Verification: `goldenTest -Pcase=go_func_type_error_result`, `go_func_pass_through`, `go_func_field_reads`, `go_field_writes`, `go_func_values` PASS; `e2eTest -Pcase=go_func_options` PASS; `:compiler:driver:test --tests StubGeneratorTest` 84/84; `:compiler:backend:test` PASS; `launcherSync`, `launcherCheck` OK; repro `/tmp/gk112/p` prints `h1` (gofmt / go vet clean).

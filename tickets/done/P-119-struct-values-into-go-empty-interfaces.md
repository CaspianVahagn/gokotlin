# P-119 · Go struct values passed into Go empty interfaces keep the Go form; named empty interfaces survive type arguments

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-105 (Q470, Q471) |
| Depends on | P-105 |
| Route | scout |
| Spec | ADR-0009 (P-105 amendment), ADR-0021 |

## Goal
A Go struct that Kotlin holds reaches Go code through an `interface{}` (or named empty interface) parameter in the form Go code expects (the value, as Go itself would pass it), and `List<Msg>` / `() -> Msg`-shaped types keep the named Go type.

## Scope
- in:
  - Q470: when a stub struct class (held as `*T`) is passed where Go expects an empty interface (`any`, `uv.Event`, `tea.Msg`), decide the form: the value `*p` (Go's usual idiom for message structs) or the pointer; base the rule on bind data where it exists (does the package ever use `*T` as that interface? which methods are on the pointer receiver?) and document it as an ADR-0009 amendment; a Kotlin class (not a stub struct) stays a pointer
  - Q471: the `@GoNamedType` of a named empty interface is kept through type arguments (lists, pairs, function types), or a call whose Go type would mismatch gets a diagnostic instead of a Go compile error
  - e2e: extend `tests/e2e/go_value_structs` (`describe(direct)` must print the matching branch), plus a case with `List<Msg>` / `() -> Msg` going into Go
- out: P-109 (it may use this, does not depend on it)

## Acceptance criteria
- [ ] `go_value_structs`: a Kotlin-held `Key` passed to a Go `switch v.(type) { case Key: }` matches
- [ ] `List<Msg>` into a Go `[]Msg` parameter compiles (or is a clear diagnostic)
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
- Date: 2026-12-07
- Summary: Q470: a stub struct held as `*T` is sent as the value `*p` where Go expects an empty interface: an `Any` argument of a Go function/method (`callArgs`), any value that `exprAs` converts to a named empty interface (`@GoNamedType` Any: fields, `() -> Msg` lambda results), `listOf(...)` literals and `List<Key>` widened to `[]Msg` (`rt.WidenStructList`). Nullable: `rt.StructValue[I](p)` (null is the nil interface). Structs with a `recv = "pointer"` member stay pointers; Kotlin classes stay pointers. Q471: the annotation already survives in written types (`List<Msg>`, `() -> []Msg`, variables), the e2e covers them; the one real failure, `Pair<Int, List<Tick>>` as `Pair<Int, List<Msg>>` (a run-time ClassCastException from `rt.WidenPair`), is now a diagnostic (golden `pair_list_widen_unsupported`).
- Deviations from ticket/spec (+ ADR link): rule documented in the ADR-0009 P-119 amendment. Decision by static type: a struct stored as `Any` first, and Go variadic `...any` arguments, are unchanged.
- Findings / open questions added to docs/open-questions.md: Q470, Q471 resolved.
- Verification: `:cli:installDist`; `e2eTest -Pcase=go_value_structs`; `check e2eTest --continue` (BUILD SUCCESSFUL, 16 e2e passed, no golden changed); `(cd rt && go vet ./... && go test ./...)`; docs republished.

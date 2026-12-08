# P-140 · Generic lowering gaps (invalid Go) and non-null Go channel results

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-139 (sentinel review 2026-12-08) |
| Depends on | P-129, P-137 |
| Route | scout |
| Spec | CLAUDE.md Definition of Done ("unsupported constructs → a GoktDiagnostic, never silently wrong Go"), ADR-0024, ADR-0009 (P-127 amendment) |

## Goal
Generic code either compiles to valid Go or gets a diagnostic, and Go functions that return channels do not need `!!`.

## Scope
- in (bug): `fun <K, V> f(m: Map<K, V>, k: K): V = m[k] ?: throw IllegalStateException()` emits Go that does not compile (`_t1.Value undefined (type *V ...)`): fix the lowering of a nullable map lookup with a type-parameter value type, or report it.
- in (bug): a type parameter used as a map key / with `indexOf` inside a **member of a generic class** (or other positions not covered by P-129's `TypeMapper.keyUses`) does not get the Go `comparable` constraint, so `go build` fails. Extend `keyUses` (P-129) to every position that needs `==`/map key on a `T`.
- in: Go functions returning a channel (`time.After`, `Timer.C`, `Ticker.C`, `context.Done()`) are stubbed non-null when the doc does not mention nil, like the P-127 single-pointer rule, so `onReceive(after(d))` needs no `!!` and the Go has no `rt.NotNil(...)` (ADR-0009 amendment).
- in: `for (t in ch)` over a `RecvValChan` (P-137) with the per-element pointer conversion.
- out: send / bidirectional channels of structs by value (document as unsupported if not done).

## Acceptance criteria
- [ ] goldens `generic_map_lookup_elvis`, `generic_class_key_comparable` (output equal to Kotlin JVM); e2e `go_time_channels` without `!!` and with a `for` over `ticker.c`
- [ ] `go build` never fails on generated Go from these shapes (diagnostic otherwise)
- [ ] ADR-0009 amended, `docs/dialect.md` + docs site `interop/channels.mdx` updated
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:

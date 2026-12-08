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
- [x] goldens `generic_map_lookup_elvis`, `generic_class_key_comparable` (output equal to Kotlin JVM); e2e `go_time_channels` without `!!` and with a `for` over `ticker.c`
- [x] `go build` never fails on generated Go from these shapes (diagnostic otherwise)
- [x] ADR-0009 amended, `docs/dialect.md` + docs site `interop/channels.mdx` updated
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: (1) `m[k]` of a `Map<K, V>` whose `V?` is an `rt.Opt` (type-parameter value) is `rt.LookupOpt(m, k)` (`IrToGo.intrinsicCall`, a hashed map gets `rt.OptBox(...)`), golden `generic_map_lookup_elvis`. (2) `TypeMapper.keyUses` also counts the element of `contains` / `indexOf` / `in` of a list (`slices.Contains` / `slices.Index`), so a type parameter of a generic class used so is `comparable`; hashed arguments are still reported through `argumentProblem`; golden `generic_class_key_comparable`. (3) `PackageStub.signature`: a single channel result without "nil" in the doc is non-null (`time.After`); a receive-only channel field (`Timer.C`, `Ticker.C`) is non-null; `BindingCache.DATA_REVISION` 12; ADR-0009 amended. (4) `for (t in ch)` over a `RecvValChan`: `for _t1 := range ch { t := &_t1`, `RecvValChan.iterator()` in `stdlib/src/gokotlin/Chan.kt`, `ForLoopsLowering.CHANS`. E2E `go_time_channels` has no `!!` and a `for` over `tk.c`.
- Deviations from ticket/spec (+ ADR link): `context.Context.Done()` stays nullable (`RecvChan<Unit>?`): its Go doc says "Done may return nil", the P-127 doc rule keeps it (ADR-0009 amendment P-140). Sending to a `chan time.Time` stays unsupported (out of scope, documented).
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew build check e2eTest interopTest launcherCheck` green (goldenTest 361 passed), `(cd rt && go vet && go test)` ok, `:cli:installDist` + `-p gradle-plugin check` ok.

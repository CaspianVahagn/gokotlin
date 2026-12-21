# P-429 · Go result conversions: `map[string]Struct`, unsigned-int slices, generic type aliases (EV-008, EV-009, EV-002)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
Three Go result shapes that are `unsupported: ... a result type that has no conversion to Kotlin yet (S5-07 follow-up)` today convert like their neighbours.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
- `map[string]IOCountersStat` (gopsutil `disk.IOCounters`) as `Map<String, IOCountersStat>`; a `map[string]*T` and a `[]T` of structs convert today.
- `[]uint32` (gopsutil `Process.Uids`) as `List<UInt>` (or `UIntArray`; decide with the `UInt` mapping, Q213) and the other unsigned element types.
- A generic alias result (`ui/state.NewSignal` returns `state.Signal[T]`, an alias of `coregx/signals.Signal[T]`) as the target type with the same type arguments.
Each with the exact eva repro in the findings file.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1083, Q1084, Q1085.

## Acceptance criteria
- [x] one golden per shape against a small Go package in `tests/interop` or a stdlib package with that shape; parameters of the same types checked too
- [x] bind cache version bumped if the stub schema changes
- [x] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-21
- Summary: Three new conversion tokens in the stub generator (`launcher/src/main/kotlin/StubTypes.kt`, `conv`): `mapvals` for `map[K]Struct` (key without conversion, struct by value; `rt.PtrValues` result / `rt.DerefValues` parameter), `nums:<T>` for a slice of `int32` / `uint32` / `uintptr` (`rt.ConvertNums[To](x)`, a copy in both directions; owner decision 2026-12-21: `[]uint32` is `List<UInt>`, `[]byte` stays `ByteArray`, `[]uint16` / `[]uint64` already convert unchanged as `List<UShort>` / `List<ULong>`), and a generic alias instance converts as its target with the same type arguments (`substituteTypeParams`). Backend: `GoCalls.convertPlainToken` / `convertPlainResult` (`numsResult`) and the Go-interface wrappers in `GoInterfaces.kt`. `rt/gocall.go`: `PtrValues`, `DerefValues`, `ConvertNums` (generic, no reflection) with tests. `gokt/StubTypes.go` regenerated (`launcherSync`). Test: e2e `go_result_conversions` (local Go modules `conv` and `sigs`; result and parameter of each shape, a generic alias of an interface). The eva sites `// EV-008` (`/proc/diskstats`) and `// EV-009` (`/proc/<pid>/status` UID) in `eva/sys/Sampler.kt` can go; EV-002 has no code site.
- Deviations from ticket/spec (+ ADR link): the tests are an e2e project, not goldens (goldens can only reach the standard library, which has no package with these shapes; e2e is where Go packages of the repo are bound); the bind cache needs no bump: the bind JSON is unchanged and the stub-set cache key holds the generator identity. ADR-0009 gets an amendment paragraph, `docs/dialect.md` the Go interop bullet.
- Findings / open questions added to docs/open-questions.md: none (Q1083..Q1085 closed)
- Verification: `go vet` / `go test` in rt and bind; `launcherSync launcherCheck`; `e2eTest -Pcase=go_result_conversions` (and go_generic_structs, go_map_claims, go_value_structs); `goldenTest goldenProdTest` all passed.

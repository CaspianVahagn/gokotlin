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
- [ ] one golden per shape against a small Go package in `tests/interop` or a stdlib package with that shape; parameters of the same types checked too
- [ ] bind cache version bumped if the stub schema changes
- [ ] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification:

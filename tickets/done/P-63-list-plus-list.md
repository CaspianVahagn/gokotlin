# P-63 · `List<T> + List<T>` is a `List<Any>`: `plus(Iterable)` is missing

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
`a + b` for lists, sets and maps is the Kotlin operator (`plus(elements: Iterable<T>)`), not `plus(element)` with `T = Any`.

## Scope
- in: `Collection<T>.plus(Iterable<T>)`, `plus(Array<T>)`, `minus`, `Set` and `Map` forms; overload resolution picks the Iterable form for a list argument
- out: `+=` on a `var` list beyond what the same function gives

## Deliverables
- `stdlib/src/kotlin/collections/Transforms.kt`, golden case `list_plus_list`, `docs/dialect.md` (Collections)

## Acceptance criteria
- [x] `val c: List<F> = a + b` compiles and has the elements of both; `a + x` still appends one element
- [ ] `launcher/`: `concat()` in `CommandTable.kt` is replaced by `+`
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: `jvmCommands + nativeCommands` gave `Initializer type mismatch: expected 'List<Command>', actual 'List<Any>'` (only `List<T>.plus(element: T)` exists, `stdlib/.../Transforms.kt:242`). The launcher has `concat(a, b)`.

## Completion note
- Date: 2026-12-04
- Summary: the cause was that only `List<T>.plus(element: T)` was declared, so `a + b` had `T = Any`. Added `List.plus(List | Iterable | Array | Set)`, `List.minus(List | Set)`, `Set.plus(element | Set | List)`, `Set.minus(element | Set)` (`Transforms.kt`), `Map.plus(Pair | Map)` and `Map.minus(key)` (`MapTransforms.kt`); resolution prefers the more specific overload, `a + x` still appends one element. Golden `list_plus_list` (`F` class lists, ints, set, map forms). `docs/dialect.md` Transforms table.
- Deviations: a `Set` cannot be an `Iterable` argument in Go (a map), so there is one overload per argument type (Q372). "`launcher/`: `concat()` replaced by `+`" not done (brief: do not touch `launcher/`; P-69, Q373).
- Findings / open questions added to docs/open-questions.md: Q370 to Q373. New ticket: P-69.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest interopTest` green; `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` green; IDE probe on the new goldens shows no `e: file:` line.

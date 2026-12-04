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
- [ ] `val c: List<F> = a + b` compiles and has the elements of both; `a + x` still appends one element
- [ ] `launcher/`: `concat()` in `CommandTable.kt` is replaced by `+`
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: `jvmCommands + nativeCommands` gave `Initializer type mismatch: expected 'List<Command>', actual 'List<Any>'` (only `List<T>.plus(element: T)` exists, `stdlib/.../Transforms.kt:242`). The launcher has `concat(a, b)`.

# P-662 · `Unit?`, and `Unit` as the result of a function type `() -> T`

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | P-648 |
| Route | research and an ADR first, then major |
| Spec | docs/adr/0003-generics.md (*`Unit`*), docs/dialect.md; Q1056, Q1242 |

## Goal
Decide whether `Unit?` gets a Go type and whether a lambda without a value may go where a `() -> T` is expected; then build it, or close it in the Won't fix list.

## Evidence
P-648 made a list of `Unit` a `[]struct{}`. These stay diagnostics (golden `list_of_unit_unsupported`), all valid Kotlin:
- `runCatching { check() }.getOrNull()`, `val u: Unit? = null`, `listOf(Unit, null)`: `Unit?` has no Go type. The box `*struct{}` fits the rule of ADR-0003, but Go does not promise that two pointers to a `struct{}` differ or are equal, so every comparison has to go through the value; and `x?.let { println(it) }`, a `Unit?` that nobody reads, has to stay a statement. The lowerings ask `isUnit`, which is false for `Unit?`, at about 70 places.
- `sequenceOf(1).map { println(it) }`, `run2 { println() }` with `fun <T> run2(f: () -> T): T`: `() -> Unit` is a `func()` and `() -> T` a `func() T`. The lambda would need a result `struct{}` when its place asks for one, a function value an adapter (as `() -> Any` has already).
- `m[0] == Unit`, `m[0].toString()`, `arrayOf(Unit)`: small, only the operator, the call and the element type are missing.
- `mapOf("a" to Unit)`: `map[string]struct{}` is the Go type of a set, whose text and equality `rt` would use. Needs another type, or stays reported.

## Acceptance criteria
- [ ] ADR (an amendment of ADR-0003) accepted by the owner before code
- [ ] Golden with the output of JVM Kotlin for what is built; `list_of_unit_unsupported` keeps the rest
- [ ] Q1056 and Q1242 closed
- [ ] Definition of Done (CLAUDE.md) satisfied

# P-662 · `Unit?`, and `Unit` as the result of a function type `() -> T`

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | P-648 |
| Route | major |
| Spec | docs/adr/0003-generics.md (addendum P-662), docs/dialect.md; Q1056, Q1242 |

## Goal
Build what the addendum P-662 of ADR-0003 accepts; the rest stays refused with a diagnostic.

## Owner decision (2026-12-27)
Built: a lambda or function value without a result where `() -> T` is expected, and the small gaps (`==`, `toString()`, `arrayOf(Unit)`). Refused, in the Won't fix list: `Unit?` and a map with `Unit` values.

## Evidence
P-648 made a list of `Unit` a `[]struct{}`. These stay diagnostics (golden `list_of_unit_unsupported`), all valid Kotlin:
- `runCatching { check() }.getOrNull()`, `val u: Unit? = null`, `listOf(Unit, null)`: `Unit?` has no Go type. The box `*struct{}` fits the rule of ADR-0003, but Go does not promise that two pointers to a `struct{}` differ or are equal, so every comparison has to go through the value; and `x?.let { println(it) }`, a `Unit?` that nobody reads, has to stay a statement. The lowerings ask `isUnit`, which is false for `Unit?`, at about 70 places.
- `sequenceOf(1).map { println(it) }`, `run2 { println() }` with `fun <T> run2(f: () -> T): T`: `() -> Unit` is a `func()` and `() -> T` a `func() T`. The lambda would need a result `struct{}` when its place asks for one, a function value an adapter (as `() -> Any` has already).
- `m[0] == Unit`, `m[0].toString()`, `arrayOf(Unit)`: small, only the operator, the call and the element type are missing.
- `mapOf("a" to Unit)`: `map[string]struct{}` is the Go type of a set, whose text and equality `rt` would use. Needs another type, or stays reported.

## Acceptance criteria
- [x] ADR (an amendment of ADR-0003) accepted by the owner before code
- [x] Golden with the output of JVM Kotlin for what is built; `list_of_unit_unsupported` keeps the rest
- [x] The Go of existing programs is unchanged: no lambda gains a result where none is needed
- [x] Q1056 and Q1242 closed (won't fix, see CHANGELOG.md)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- `TypeMapper.instantiate` gives the declared type of a parameter, property or result its type arguments, and marks a function result that is a type parameter with `T = Unit` (or `Nothing`) with the internal type `unitResult`, Go's `struct{}`. Only these places convert: a lambda is printed with the result, a function value gets an adapter (evaluated once; a function of the program or a `val` is named in it), and a `() -> T` read as a `() -> Unit` gets the opposite adapter. The type `() -> Unit` itself is still `func()`.
- Covered: arguments, `vararg`, default values, constructors, properties, members, extensions, `suspend`, `lazy`, the sequence functions, a `fun interface` made from a lambda, `::f` of a generic function, `return@label`, `Nothing` as the result.
- The value `Unit`: `==`, `!=`, `===`, `equals`, `toString`, `hashCode`, `when (u) { Unit -> }`, `arrayOf(Unit)`; a call without a result as an element or in a string template.
- Refused with a message that says what to write: such functions in a list or map that exists already, a `() -> T?`. `Unit?` and a map with `Unit` values are on the Won't fix list; Q717, Q1056 and Q1242 are closed.
- Changed goldens: `list_of_unit_unsupported`, `generics_unsupported` and `callable_reference_unsupported` lost the lines that compile now. No other Go changed.
- Goldens `unit_result_lambda`, `unit_result_members`, `unit_result_sequence`, `unit_result_suspend`, `unit_result_fun_interface`, `unit_result_places`, `unit_value_operations` (output of JVM Kotlin), `unit_result_unsupported`.
- Found: P-696 (a class that implements `Cmd<Unit>`: Go that does not compile, as in 0.20.0-alpha).

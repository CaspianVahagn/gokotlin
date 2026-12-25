# P-512 · A null `Chan` given to `Any?` or a type parameter is not null

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-494 |
| Route | scout |
| Spec | docs/dialect.md (channels, nullability); P-462 (`FuncOrNil`) |

## Goal
**Silently wrong** (found by P-494): `val x: Any? = gate()` with `fun gate(): Chan<Unit>? = null` has `x == null` false and prints `<nil>`; `fun <T> show(x: T) { println(x) }` with `show(gate())` prints `<nil>`.

## Scope
- in: a nil channel becomes a nil `any` at every conversion (argument, assignment, result, collection element, vararg, template), as `rt.FuncOrNil` does for functions
- in: check the other stdlib types that are typed nils in Go (`Job?`, `ByteBuilder?`, `Result?`, `Sequence?`) with `== null`, `is`, `?:` and in a `List<Any?>`

## Acceptance criteria
- [ ] Golden with every kind above; expected output from the rules of Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

# P-513 · `x in list` with a nullable `x`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (collections) |

## Goal
**Does not compile** (found by P-490): `val x: Int? = 1; println(x in listOf<Int>(1))` is `Argument type mismatch: actual type is 'Int?', but 'Int' was expected`; Kotlin accepts it through the extension `contains` with `@OnlyInputTypes`.

## Scope
- in: `contains` / `in`, `indexOf`, `lastIndexOf`, `remove` with a wider or nullable element type, also `containsKey`, `containsValue` and `map[key]`; a null in a collection without nulls is false, -1 or null

## Acceptance criteria
- [ ] Golden equal to JVM Kotlin for `Int?`, `String?`, an enum, a data class and a class
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

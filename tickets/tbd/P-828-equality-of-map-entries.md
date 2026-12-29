# P-828 · `==` of two map entries is refused

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 or later |
| Depends on | P-812 |
| Route | major |
| Spec | docs/dialect.md (map entries), ADR-0021 |

## Goal
`==` and `!=` of two `Map.Entry` values work as on the JVM.

```kotlin
fun main() { val a = mapOf(1 to 2).entries.first(); val b = mapOf(1 to 2).entries.first(); println(a == b) } // JVM true
```
Today: ``unsupported: `==` / `!=` of `Map.Entry<Int, Int>` and `Map.Entry<Int, Int>` ``, without a way out.

## Scope
- in: `rt.Entry` already has `Equals`, so the branch that P-812 added for `IndexedValue` may take entries too; nullable entries
- in: the `===` refusal of an `IndexedValue` ends with a hint about `GoError`, which does not help: another text

## Acceptance criteria
- [ ] Golden, same output as the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-812 (2026-12-29); old.

## Completion note

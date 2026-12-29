# P-816 · A pointer-receiver method on a named Go slice changes a temporary copy

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-799 |
| Route | major |
| Spec | docs/dialect.md (defined map and slice types), Q163 |

## Goal
**Silently wrong.** The method changes the variable or property itself:

```kotlin
import go.go.scanner.ErrorList
import go.go.token.Position
class H { val list = ErrorList() }
fun main() {
    var n: ErrorList? = ErrorList()
    if (n != null) n.add(Position(), "x")
    println(n!!.len())        // 0, expected 1
    val h = H()
    with(h.list) { add(Position(), "a"); add(Position(), "b") }
    println(h.list.len())     // 0, expected 2
}
```

## Scope
- in: smart casts, `!!`, `?.`, the receiver of `with` / `apply` / `run` / `let`; `Buffers.writeTo` goes the same way
- in: other named non-struct types with pointer receivers (`slog.Level`)
- in: where only a copy can change (a parameter, an element, a call result), decide between a warning and the message that `add` of P-799 gives
- in: then `add` of P-799 works in the same places instead of being refused
- place: `GoPointerReceiverLowering`, the temporary for a receiver that is not addressable

## Acceptance criteria
- [ ] The program above prints 1 and 2, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-799 (2026-12-29). The smart-cast half is reproduced on the compiler before P-799.

## Completion note

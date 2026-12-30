# P-841 · Go that crashes the Go compiler

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-830 |
| Route | major |
| Spec | compiler/backend |

## Goal
No program makes `go build` crash with a nil dereference in `ssagen`.

## Scope
Reproduced with 0.22.1-alpha (`cmd/compile/internal/ssagen.(*state).stmt`, `Block.AddEdgeTo`):

```kotlin
fun main() { sequenceOf(1, 2).takeWhile { _ -> listOf<String?>("a").last { y -> true } != null }.forEach { s -> val value = sequenceOf("Zoe", "ab").first(); println(value) } }
```

- in: the smallest Go that crashes the compiler, checked with Go 1.26 and 1.27; which form of ours causes it (labels, a jump out of dead code?), and other Go for it
- in: the small Go program in the ticket, so that the owner can report it to the Go project; no report without being asked

## Acceptance criteria
- [ ] Golden with the program; the output is the one of the JVM
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

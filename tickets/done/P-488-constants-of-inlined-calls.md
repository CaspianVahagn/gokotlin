# P-488 · Constants of an inlined call that Go does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-484 |
| Route | scout |
| Spec | docs/dialect.md; CLAUDE.md, Definition of Done |

## Goal
An inline function whose body is decided by constant arguments never leaves Go that does not compile.

## Evidence
- Q1231 (found reviewing P-484): `inline fun nul(i: Int): Int? { if (i < 0) return null; return i }`, `if (nul(-1) == null) println("a")` is `if nil == nil`, go vet: `invalid operation: nil == nil (operator == not defined on untyped nil)`. The program with more forms and the output of JVM Kotlin: `/tmp/sentinel/nullcase/zz_n.kt` and `.out`
- Q1230: a temporary whose only read is in code dropped after `SingleUseTemporaries` stays declared ("declared and not used"); see the row in `docs/open-questions.md`

## Scope
- in: `==`, `!=`, `===`, `!==`, `when (x) { null -> }`, `?.`, `?:` with a null constant on both sides or beside a constant that is not null, in the program's own inline functions and the stdlib's, for boxes, classes, strings, collections, functions and type parameters; also written without an inline function
- in: the branch that a decided condition drops is dropped cleanly (no dead code, no unread temporary, no unused import); an operand with an effect still runs
- in: Q1230: the cause, not the one function; a temporary with an effect in its initializer keeps the effect
- in: a generated table: small inline functions (early return, `when`, elvis, nested inline calls) called with constant and with computed arguments, compared with JVM Kotlin

## Acceptance criteria
- [x] the program of the evidence and the table are goldens or rows of one, with the output of JVM Kotlin
- [x] both Q rows closed
- [x] generated Go of the five demo projects unchanged or each difference explained
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-24. Cause: the value of a decided inlined call is the literal `null` only after `ReturnableBlocks`, so nothing decided the comparison and Go got an untyped `nil` where it needs a type.

- `InlinedConstantConditions(nulls = true)` runs a second time, after `ReturnableBlocks`: it decides `==`, `===`, `is` against a literal `null` (both sides, or beside a value that is never null), and with that `when`, `if`, `&&`, `||`, `!`, `?.`, `?:`, `while`. What an operand does stays as statements before. The operand of `!!` and a string template operand that does something get a variable of their type.
- Q1230, the cause: a block ending in `return` was not seen as never completing, so the code after a decided `if (..) { return }` stayed in the IR, read the temporaries, and was dropped only by the emitter. It is cut now; `UnreadTemporaries` (new, after the last pass that removes code) drops a compiler temporary that nothing reads and keeps an effect of its initializer.
- Found on the way, fixed: `GoTidy` threw `IndexOutOfBoundsException` when it removed two `name = nil` in one list; a lambda `val` or a non-null `String` compared with `null` in the program was "declared and not used".
- Tests: golden `inline_null_constants` (the reviewer's forms, operands with effects, top-level and class initializers, rows of the generated table; output of JVM Kotlin 2.4.21). A generated table of 920 forms was compared with JVM Kotlin during the work: no difference beyond the identity hashes of `toString`.
- Demo projects (eva-ui-task-manager, goktmark, gokt-mqqt, gokt-realword, nats-gokt): generated Go unchanged, `go vet` and `gofmt` clean.
- Not covered, diagnostics rather than broken Go: `null!!` written literally is "`!!` on kotlin.Nothing? is unsupported" (as before). No dialect change, docs site unchanged.


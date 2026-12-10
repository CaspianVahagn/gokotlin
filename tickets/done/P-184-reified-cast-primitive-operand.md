# P-184 · Reified casts of a primitive, `String` or `null` operand after inlining (Q517)

| Field | Value |
|---|---|
| Stage / WP | follow-up, 2026-12-10 |
| Depends on | P-157, P-177 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | Q517 (found in P-177) |

## Goal
`safe<Int>("x")`, `topLevel<String>("s")` and `nullableCast<PingA>(null)` of an inline reified cast compile and behave as on the JVM.

## Scope
- in: `operatorTarget` (P-157) accepts a primitive / `String` / `Nothing?` operand after inlining: box to `any` and assert, identity for the same type, `nil` for `null`

## Acceptance criteria
- [x] golden covering the three examples, top-level and member forms
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `IrToGo.typeOperator` gets a branch for an operand that is no Go interface value (`valueOperand`): a primitive or `String` value, a box of one (`Int?`, `*int`) or the `null` literal, cast to or tested for a target that is not a type parameter (`valueOperandOperator`). A primitive is an instance of `Any` and of its own class only, so the static types decide as on the JVM: the same type is the value (`as? T` / `as T?` its box `rt.Ptr(v)`), `Any` is `any(v)`, `null as T?` / `null as? T` / a safe cast of a literal that cannot succeed is the typed nil (`(*int)(nil)`, `(*PingA)(nil)`), `is` / `!is` a constant (`rt.Const(x, …)` when the operand is not a literal). What must throw stays the run-time cast on the value as an `any`, which keeps the message of every other cast: `"x" as Int` is `rt.As[int]("x", "kotlin.Int")` (ClassCastException), `null as PingA` is `rt.As[*PingA](nil, "PingA")` (NullPointerException), `"x" as Int?` is `rt.AsPtrOrNilCast`. An operand other than a literal is never dropped (a safe cast of `next()` that cannot succeed is `rt.AsPtrOrNil[int](_t1)`, which evaluates it). A box is tested against nil (`n is Int` is `n != nil`), `as? Int` of it is the box itself, a cast that can fail asserts on `rt.AnyOrNil(n)`. A type-parameter target (`x as T?` with `x: Int?` in a generic function, `if (x is T)` of an `Int` in the Go copy of an inline member) is accepted by `operatorTarget` and asserts on `castOperand` (the box unwrapped by `rt.AnyOrNil`); a value operand never takes the comma-ok narrowing of `if (x is T)` (`narrowingTest`), Go asserts only on interface values. The same holds for such operands written directly (`n is Int` of an `Int?`, `n as? Any`), which were unsupported before as well. Golden `reified_cast_primitive_operand`: the three examples in member (`b.safe<Int>("x")`, `b.nullableCast<PingA>(null)`, `b.cast<Int>`) and top-level forms, `Long` vs `Int`, `Char`, `Any`, a class and an interface target, `ClassCastException` / `NullPointerException` cases, an operand with a side effect, nullable operands, `is` tests, direct forms. Docs: `docs/dialect.md` Casts (table row, operand bullet, new P-184 bullet; the Q517 sentence of P-177 removed).
- Deviations from ticket/spec (+ ADR link): none. Folding is preferred over "box to `any` and assert" (brief); the assertion stays only where Kotlin throws or where a non-literal operand must still be evaluated.
- Findings / open questions added to docs/open-questions.md: Q517 resolved. Still unsupported (reported as before): a supertype target other than `Any` (`x as? Comparable<Int>`, `CharSequence`, `Number`), an enum or value-class target, a `null` operand that is not the literal.
- Verification: `./gradlew goldenTest -Pcase=reified_cast_primitive_operand` PASS (before: 38 `unsupported` errors); `./gradlew build` (405 goldens + debug cases, unit tests, launcherCheck, interopTest) PASS. A probe after that run found that `narrowingTest` took `if (x is T)` of an `Int` in the Go copy `B_isIt[S, T any]` for a comma-ok assertion (`x.(T)`, vet: not an interface); fixed (a value operand never narrows, the test is `rt.Is[T](x)`) and pinned in the golden (`isIt`); that fix is covered by the full `./gradlew build` and `./gradlew e2eTest` of P-181 (the next commit on top).

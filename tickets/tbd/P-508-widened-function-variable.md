# P-508 · A function `var` converted to a wider function type follows later assignments

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The conversion of a function value to a wider function type keeps the function of that moment.

## Evidence (reproduced with 0.19.0-alpha)
**Silently wrong.** `var f: () -> Dog = { Dog("a") }; val g: () -> Animal = f; f = { Dog("b") }; println(g().n)` prints `b`, Kotlin `a`. `IrToGo.funcWiden` takes any `IrGetValue` for simple and calls the
variable inside the adapter closure (`func() Animal { return f() }`), which Go captures by reference. The `fun interface` conversions of P-491 ask for `isVar` themselves.

## Scope
- in: a local `var`; check a captured `var` and a property as well
- out: —

## Acceptance criteria
- [ ] a golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

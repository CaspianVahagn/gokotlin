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
- [x] a golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `IrToGo.fixedFunction` says which function expressions the adapter closure may name (a `val`, a parameter nobody assigns, a named function); anything else (a `var`, captured, a property, `lateinit`, a nullable
  one, an element) is evaluated once at the conversion. Used by the conversions of function types and of `fun interface`s.
- Golden: `function_var_widened`
- Deviations from ticket/spec: none
- Findings: none
- Verification: `./gradlew goldenTest` 849 passed, 0 failed; `:compiler:backend:test :compiler:driver:test :compiler:goast:test :compiler:frontend-bridge:test` and `launcherCheck` successful (launcher Go unchanged); `rt`: `go vet`, `go test` ok; the probes also with `--prod`. The new goldens fail with the compiler of HEAD (eca996a2). Docs site sources edited, not published

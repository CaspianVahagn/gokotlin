# 0065 · A builder beside its class is `BuildX`, beside its property `WithX`

## Status

Accepted (owner, 2026-12-25). Settles the draft of ADR-0047, amendment P-446.

## Date

2026-12-25

## Context

The two standard forms of a Kotlin DSL name a function like the thing it builds: `fun scene(block: Scene.() -> Unit)` beside `class Scene`, `fun cannon { }` beside
`val cannon`. In Go both names are `Scene` / `Cannon`, and by ADR-0047 the function got `_2` and a warning (gokt-physics PH-012).

## Decision

1. **A builder** is a function (no property accessor) whose last parameter is a function type: a lambda with or without a receiver, `suspend` or nullable; not a `vararg`.
2. A **top-level** builder whose Go name is the name of a **class, interface or enum class** of its package (or the Go type of a `@GoName` class) is `Build` + that name.
3. A **member** builder whose Go name is that of a **property** of its class, declared or inherited, is `With` + that name. Member extensions too.
4. An unexported name is `buildScene` / `withCannon`. No warning.
5. Every other clash keeps ADR-0047: a function that is no builder, a top-level function against a property or an object (its value is a variable), a top-level
   extension (`Scene_group` names its receiver already), two declarations of other kinds.
6. `@GoName` wins, as before: nothing is renamed that has one.
7. **Overloads** of one name are told apart by their parameters first (`Shape_Function0Int`) and so meet no type: they keep those names.
8. When `BuildX` / `WithX` is wanted or taken by another declaration, the function keeps its name, gets `_2` and the warning of ADR-0047 (also an `inline` one).
9. The answer reads which names the declarations of the scope want, never their order, so files and declarations can be moved.
10. **A hierarchy has one name**, decided by its root: an override takes the name of the member it overrides (as for every member). A class that adds a property `x`
    beside an inherited member `x(block)` renames the property, as before.
11. A library header records the name, so a program that uses the library reads it from there.

## Consequences

- **Breaking** for Go code that calls `Scene_2` / `Cannon_2` of a gokotlin program or library.
- The export check no longer rejects these two shapes: the name does not depend on declaration order.
- Adding a class `Scene` to a package renames its builder `Scene` to `BuildScene`; before it renamed it to `Scene_2`.

## Alternatives rejected

- `@GoName` on every builder (the state before): every DSL needs annotations.
- A suffix (`SceneBuilder`): clashes with the builder classes that DSLs name so.

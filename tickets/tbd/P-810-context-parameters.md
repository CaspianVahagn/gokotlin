# P-810 · Support context parameters

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-801 |
| Route | major |
| Spec | docs/dialect.md ("Lambdas with receiver"), ADR-0029 |

## Goal
`context(l: Log) fun work(n: Int)` is `func Work(l *Log, n int)` in Go, and a call passes the value. Decision of the owner (2026-12-29): build it. Until then P-801 reports every context parameter with the declaration to write instead, which is a safe state.

## What the spike of P-801 showed (2026-12-29)
- A pass placed first in `Phases.kt` turns `IrParameterKind.Context` into `Regular` and names the unnamed ones (`_`). fir2ir already puts the contexts first in parameters and arguments, so calls need no change:

```kotlin
override fun visitFunction(declaration: IrFunction) {
    for ((i, p) in declaration.parameters.withIndex()) if (p.kind == IrParameterKind.Context) {
        p.kind = IrParameterKind.Regular
        if (!p.name.asString().all { it.isJavaIdentifierPart() } || p.name.asString() == "_") p.name = Name.identifier("ctx$i")
    }
    super.visitFunction(declaration)
}
```

- `Standard.kt` got `context(context: A) public inline fun <A> contextOf(): A = context` and `public inline fun <T, R> context(with: T, block: context(T) () -> R): R = block(with)`.
- 34 of 35 probes printed what JVM Kotlin prints; the other one is refused for an unrelated `is Function<*>`. Covered: top-level functions, members, overrides, interfaces, `by` delegation, extension and local functions, properties, operators, generics, defaults, `vararg`, overloads, function types and lambdas, inline functions.

## Scope
- in: the pass; `contextOf` and `context` for one and several values; type inference in the sample projects (P-337), because `context` is a new public name
- in: `LibraryHeader.kt` (an inferred contextual function type), `FreshCollectionTypes.kt` (expects the receiver first), the messages of `TestLowering` and of `funcLit`; look through the other backend files that name `IrParameterKind`
- in: Go names of `context(l: Log) fun work()` beside `fun work(l: Log)`, exported names and `api.txt`; `suspend` functions and `path:` libraries compared with the JVM
- in: callable references stay refused by Kotlin 2.5 without a flag; a message of ours
- in: `ContextParameters.kt` and its goldens shrink to what is still refused

## Acceptance criteria
- [x] Decision of the owner (2026-12-29: yes)
- [ ] The output of JVM Kotlin 2.5.0 for all forms of the golden `context_parameters_unsupported` that Kotlin allows
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

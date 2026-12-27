# P-696 · A class that fills in `Unit` for a type parameter is no value of the interface in Go

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | P-662 |
| Route | major |
| Spec | docs/adr/0003-generics.md, docs/dialect.md |

## Goal
A class or object that implements `Cmd<Unit>` works where the interface or the base class is expected.

## Evidence
Found by P-662, 2026-12-27; the same with 0.20.0-alpha. Each is "the compiler generated Go that does not type-check":

```kotlin
interface Cmd<T> { fun exec(): T }
class C : Cmd<Unit> { override fun exec() { println("c") } }        // have Exec(), want Exec() struct{}
val c: Cmd<Unit> = C()
val o = object : Cmd<Unit> { override fun exec() { println("o") } } // the same

interface H<T> { fun on(f: () -> T) }
class I : H<Unit> { override fun on(f: () -> Unit) { f() } }        // have On(func()), want On(func() struct{})

abstract class Tmpl<T> { abstract fun make(): T; open fun dflt(x: T): T = x }
class U : Tmpl<Unit>() { override fun make() { }; override fun dflt(x: Unit) { } }
```

A `fun interface` made from a lambda works since P-662.

## Scope
- in: overrides of a member whose declared result is a type parameter, or that takes a function which returns one, in a class, an object and an anonymous object; calls of them on the class itself and through the interface. `functionBody` and `unitResult` of P-662 (IrToGo, TypeMapper) give a declaration a `struct{}` result
- out: a member `T?` with `T = Unit` (a `Unit?`, Won't fix list)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] The Go of a class that implements no such member is unchanged
- [ ] Definition of Done (CLAUDE.md) satisfied

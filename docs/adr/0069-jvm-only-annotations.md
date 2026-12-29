# 0069 · Annotations that only the JVM needs: allowed, without effect, with a warning

## Status

Accepted (2026-12-29 by the owner). Replaces the reason behind P-411 and P-422 (JVM sources compile without an edit). Amends ADR-0055 (`@JvmInline`, P-514).

## Context

gokotlin is a dialect: Kotlin's syntax, Go's semantics, a Go binary. There is no JVM. That JVM code can be copied over and behaves the same is not a goal.

`value class` is the language feature, on every Kotlin platform. `@JvmInline` is a marker for the JVM alone: there it asks for the class to be stored as its bare value. In gokotlin a `value class` is a Go value without it: a named Go type for one property, a Go struct for several (ADR-0055). `@JvmStatic`, `@JvmField`, `@JvmOverloads` and `@JvmName` shape the bytecode that Java callers see, and there are no Java callers.

Since P-411 and P-422 these names resolve and do nothing, without a word to the user. Kotlin 2.5 raised the question again. Its frontend has two sets of rules: a class with `@JvmInline` is an inline class (one property, no typed `equals`, `( )` calls `componentN()`), a class without it a full value class (`( )` reads by name). To follow the JVM would mean two kinds of value class with the same Go.

## Decision

1. **There is one kind of value class.** `@JvmInline value class` is a `value class`, with the rules of Kotlin's full value classes: several properties, `( )` reads by name.
2. **`@JvmInline`, `@JvmStatic`, `@JvmField`, `@JvmOverloads` and `@JvmName` are allowed and have no effect.** They resolve without an import.
3. **The compiler warns at each use** in the user's files, and says that the annotation has no effect. `@Suppress` turns it off. Kotlin/JS and Kotlin/Native have a reason to stay silent, because the same common code may be compiled for the JVM too; gokotlin code is not.
4. **"As on the JVM" is no reason for a rule or a feature.** JVM Kotlin stays the reference for the *result* of a program where the dialect does not say otherwise.

## Alternatives

| Alternative | Why not |
|---|---|
| The JVM's rules for a class with `@JvmInline` (first version of P-514) | two kinds of value class with the same Go; confusing |
| An error | the annotation does no harm, and the program means the same without it |
| No warning (until 0.21.0-alpha) | the reader believes that the annotation does something |

## Consequences

- `val (x) = v` of an annotated class reads the property `x`; it does not call `component1()`, unlike on the JVM.
- The frontend bridge needs no support for `@JvmInline`; the warnings are in `UserCheckers`.
- The IDE plugin does not show the warnings of the compiler. For a class with `@JvmInline` IntelliJ applies the JVM's rules and can show errors that `gokt` does not have (several properties, a typed `equals`, `val (x) = v` without `component1`); remove the annotation.

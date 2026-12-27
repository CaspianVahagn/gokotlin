# 0068 · `Any`: passing a value through is exact, guessing its type has limits

## Status

Accepted (2026-12-27 by the owner). Builds on ADR-0005 (casts) and ADR-0003 / ADR-0021 (generics).

## Context

`Any` is Go's `any`. A value in it carries its Go type, not its Kotlin type, and the two are not always the same: an enum is a named Go `int`, a `List` and an array are both slices, an object given as an `Iterator` of a wider type is behind a view. A review on 2026-12-27 found `Any` in 21 of 69 ADRs and 79 of 645 closed questions; of the 10 open questions that name it, it is the cause of four (Q96, Q574, Q669, Q904).

In ordinary Kotlin, too, needless `Any` is generally considered bad practice. It throws away what the compiler knows about a value and so undermines the static type system, one of Kotlin's biggest strengths. It is not wrong in itself, but it often shows code that is poorly modelled or not constrained enough, or hides problems that the compiler would otherwise catch.

`Any` cannot be left out: `println(x)`, `equals(other: Any?)`, `listOf(1, "a")`, Go parameters of type `any` (`slog.Info`, `fmt.Sprintf`, JSON maps) all use it, often without the word in the program.

## Decision

`Any` stays, and nothing that works today is removed.

1. **Passing through is exact.** Printing, `==`, `hashCode`, storing in a collection and handing to Go give Kotlin's result for a value in an `Any`. A difference is a bug, unless it is documented as a limit.
2. **Guessing the type has limits.** `is`, `as`, `as?` and `when` on an `Any` work for the targets listed in `docs/dialect.md` (Casts). Targets that Go cannot tell apart at run time (`is List<*>`, an enum, an erased generic) are not added at the cost of slower or less readable Go.
3. **A limit is a clear error.** What is not supported is a diagnostic with file, line and column. It says in Kotlin's terms what cannot be tested and names a way out.
4. **Never silently wrong.** A silently wrong type test in realistic code is a bug and is fixed. A rare case whose fix would cost correct programs goes to the Won't fix list with the owner's decision (P-734).
5. **The documentation advises against needless `Any`** and shows what to use instead.

## What to use instead

| Instead of `Any` for | Use |
|---|---|
| one of several known kinds of value | a sealed interface and an exhaustive `when` |
| a value of a type the function does not care about | a type parameter `T` |
| values that share a behaviour | an interface with that behaviour, or a bound `T : Shape` |
| JSON or a database row | a class to decode into |

`Any` is right where the type is truly open: `equals(other: Any?)`, log arguments, Go APIs that take `any`.

## Consequences

- A new finding about `Any` is sorted by this rule: passing through is a bug; type guessing is a diagnostic, a silent error to fix, or a Won't fix entry.
- The current message of an unsupported test does not meet point 3 (`instanceof from kotlin.Any to kotlin.collections.List (the operand must be ...; S3-08)`): P-743.
- Q669 and Q904 differ silently today when values are passed through; they stay open.

## Alternatives considered

- **Refuse `Any` in signatures, or warn about it**: rejected. It is ordinary Kotlin, and `equals` and Go APIs need it.
- **Box every value in an `Any` with its Kotlin type**: every type test would be exact, but Go code would receive the box instead of the value, and each conversion would allocate.

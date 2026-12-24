# 0059 · Kotlin's contract holds where Go has no rule; `coerceIn` rejects an empty range

## Status

Accepted (owner, 2026-12-24).

## Date

2026-12-24

## Context

The plan says: Kotlin syntax, and Go semantics where the two differ. That does not decide the case of a Kotlin standard library function that has no counterpart in Go.

`x.coerceIn(min, max)` with `min > max` is such a case. Kotlin throws `IllegalArgumentException`. gokotlin 0.18.0-alpha returns whatever its `if` chain gives, and
`docs/dialect.md` described that wrongly ("returns `min`"). For `coerceIn(5, 3)`:

| value | gokotlin 0.18.0-alpha | `min(max(v, lo), hi)` | `max(min(v, hi), lo)` | Kotlin |
|---|---|---|---|---|
| 1 | 5 | 3 | 5 | throws |
| 4 | 5 | 3 | 5 | throws |
| 9 | 3 | 3 | 5 | throws |

Go's standard library has no clamp. Its two usual spellings disagree with each other, and the result of 0.18.0-alpha is neither. Where Go's library gets an impossible
argument, it panics: `rand.IntN(0)` is `invalid argument to IntN`.

## Decision

1. Where Go has a rule (a language rule, or the function of its library that ours maps to), Go wins and `docs/dialect.md` names the difference: map order (D14), `split("")`,
   the order of `String`.
2. Where Go has none, a function that carries a Kotlin name keeps Kotlin's documented contract, its exceptions included. A result that only follows from how we
   implemented it is not a Go semantic.
3. A deviation from 2 for cost or size stays possible. It is a decision of its own, documented in `docs/dialect.md`, never a silent result.
4. First application, P-474: `coerceIn` with `min > max` throws `IllegalArgumentException` with Kotlin's message (`Cannot coerce value to an empty range: maximum 3 is less
   than minimum 5.`), in Go a panic that `catch` sees. Constant limits in the right order need no check, and none is written. `coerceAtLeast` and `coerceAtMost` have one
   limit and do not change.

## Consequences

- Swapped limits, nearly always a bug of the caller, are reported and no longer give a plausible number.
- A program can stop where it went on before. The usual case is a computed limit: `i.coerceIn(0, list.size - 1)` of an empty list is `coerceIn(0, -1)`. The change is
  listed as breaking in the release notes of 0.19.0-alpha. `coerceAtLeast(a).coerceAtMost(b)` is the form that never throws.
- Cost for computed limits: one comparison (1.8 -> 1.9 ns per call in a Go micro benchmark) and one line of generated Go.
- The rule is the measure for later findings of this kind, for example `getOrPut` on a null value (P-467). It does not reopen documented decisions.

## Alternatives rejected

- Keep the result and correct its documentation: no new exceptions, but the caller's bug stays invisible.
- Go's `min(max(v, lo), hi)`: shorter Go, but still a number for an impossible range, and other results than today for 1 and 4.

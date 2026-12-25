# P-531 · Small gaps found by the text tickets

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-497 (ranges as receivers) |
| Route | scout |
| Spec | docs/dialect.md; ADR-0021, amendments (ranges); ADR-0061 |

## Goal
Valid Kotlin that is rejected with a poor message compiles, or gets a message that names the way out.

## Evidence (found by P-501 and P-500)
- `println('a'.equals('A'))`: `operator kotlin.Char.equals is not supported`
- `val x: Any? = 1; println("a".equals(x))`: no Go mapping for `String.equals(Any?)`
- `println('a'..'e')`, `println("abc".indices)`, `val r = 'a'..'c'; println(r.toList())`: `operator kotlin.Char.rangeTo is not supported`
- `"abcd".chunked(2) { it.toString() }`: warning "Redundant call of conversion method" (the transform gets a `String`, not a `CharSequence`)
- `fun f(s: CharSequence?)`: unsupported type (Q1051)
- `s.replaceFirstChar { c -> if (n > 1) c.uppercase() else if (n == 1) (t ?: "-") else "$c$c" }`: `unsupported: type kotlin.CharSequence` (0.19.0-alpha too; found in the review of P-497)
- readability: `a.last().code - b.last().code` makes the temporary `_t1 := strutil.LastChar(a)` although nothing between has an effect (golden `stdlib_collection_gaps`)

## Scope
- in: `equals` as a call for every type that has `==`; the ranges as far as ADR-0021 (amendments) covers them; a message with a way out for the rest
- out: `CharSequence` as a type of user code

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

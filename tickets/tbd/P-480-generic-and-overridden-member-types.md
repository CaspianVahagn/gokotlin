# P-480 · Members of generic classes and overriding properties whose Go types do not match

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-476 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
The Go types of a member, its overrides and references to it agree, or the program is rejected with a diagnostic.

## Evidence (reproduced with 0.18.0-alpha, "generated Go that does not type-check")
- Q1182: `open class Base(open val p: Any?)`, `class Ov(override val p: String?) : Base(p)`: `have P() *string, want P() any`. The function form is a diagnostic today ("a covariant result type"). Decide: support both (an adapter), or the same diagnostic for the property
- Q1183: `class Box<T>(val t: T?) { fun opt(): T? = t }`, `fun f(b: Box<*>): Any? = b.opt()`: `b.OptAny().Ptr undefined`
- Q1184: `val o: () -> Int? = Box(1)::opt`: a `func() rt.Opt[int]` where `func() *int` is expected
- Q571: `fun <T : Named?> namedArg(t: T)`, `fun <U : Named> optArg(u: U?) = namedArg(u)`: `rt.Opt[U] does not satisfy Named`

## Scope
- in: the same shapes for functions and properties, interfaces and classes, star projections and `out` types, bound and unbound references, `T?` with bounds
- out: new variance features that are a diagnostic today and stay one

## Acceptance criteria
- [ ] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [ ] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [ ] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

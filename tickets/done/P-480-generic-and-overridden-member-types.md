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
- [x] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [x] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [x] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-24
- Summary: Q1182, Q571 are diagnostics: `ClassCodegen.memberTypesAgree` checks accessors, interface members, abstract members and members inherited from two supertypes (functions with a body were checked already), `TypeMapper.argumentProblem` a `U?` for a `T` with a bound. Q1183, Q1184 compile: the result of an erased member is read as the `any` it is, `optAdapter` substitutes the type arguments of the receiver. Found next to them and fixed: members with a `T?` inherited from `Base<Int>` (`optDeclaration`), the setter of a delegated `var` (`<set-?>`), `one(D(1), D<Any>(1))` (`undefined: DAny`), a `MutableList` / nullable `Map` as one of another element type (diagnostic).
- Goldens: `generic_member_references`, `inherited_generic_member`, `delegated_generic_interface`, `generic_equality_type_arguments` (output of JVM Kotlin), `member_type_mismatch_errors`.
- Deviations: an adapter for covariant overrides was not written: a Go type has one method per name, and the function form was a diagnostic already.
- Findings: Q1222 (open): `override fun next(): Int?` of `Source<Int>` with `fun next(): T?` is a diagnostic; it was Go that did not compile.
- Verification: `rt`: gofmt, `go vet ./...`, `go test ./...` pass. `:compiler:goast:test`, `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test` pass. `goldenTest` 788 passed, 0 failed, 0 skipped; `interopTest`, `launcherSync`, `launcherCheck` pass (`gokt/` unchanged). Copies of the five demo projects: generated Go identical to the start state, vet and tests pass; parity goktmark 1944/0, nats-gokt 25/0, gokt-mqqt 31 same / 6 documented / 0 different; gokt-realword differs in one response, `/health` (commit hash of the build, the copy has no `.git`), the same with the start-state compiler.

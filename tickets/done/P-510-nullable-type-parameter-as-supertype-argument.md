# P-510 · `A?` as the type argument of a supertype (`class Z<A> : P<A?>`)

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-491 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Decide what `A?` as the type argument of a supertype is in Go (ADR-0021), and make every use of it compile or a diagnostic.

## Evidence (reproduced with 0.19.0-alpha)
Two outcomes today:

- `interface P<T> { fun next(): T }`, `class Z<A>(val xs: List<A>) : P<A?> { override fun next(): A? = xs.firstOrNull() }`, `val p: P<Int?> = Z(listOf(4))` is Go that does not compile: `Next() rt.Opt[int]` against `P[*int]`
- the same with `fun next(): T?` is a diagnostic at the override (P-491, golden `override_nullable_t_errors`)

`A?` is an `rt.Opt[A]` in `Z`, while a user of `Z<Int>` sees `P<Int?>`, whose Go type is `P[*int]`. In a member signature or a body `P<A?>` counts as a nested use of `A?`, so `A` is the Go type itself and the
instantiation must be nullable (`Z<Int?>`); the list of supertypes is not looked at (`TypeMapper.nullableUses`).

## Scope
Decided by the owner on 2026-12-25 (ADR-0021, amendments):
- in: a `A?` in the type arguments of a supertype counts as a nested use (`TypeMapper.nullableUses`): `Z<Int?>` compiles everywhere, `Z<Int>` is the diagnostic of ADR-0021 with the way out
- in: `P<List<A?>>`, a supertype of a supertype, `object : P<A?>`, `I<A?> by b`, a library package
- out: a wrapper at the conversion

## Acceptance criteria
- [x] Goldens for the accepted forms and the diagnostic; **Breaking** in the changelog
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. `TypeMapper.nullableTexts` counts an `A?` in the type arguments of a supertype (also of nested classes and of type parameter bounds) as a nested use, and follows a type parameter that is handed on to a declaration with such a use. `Z<Int?>` is `Z[*int]` and a `P[*int]`; `Z<Int>` is the diagnostic of ADR-0021, which now names the use it is about. The header of a library records the parameters (`nullable=A`).

**Breaking**, more than the ticket names: handing on (`fun <B> use(x: B) = Holder(x).last()` with a `List<T?>` in `Holder`) needs a nullable argument too. It compiled before and read the null of `use(1)` as `0`. Also fixed: a library whose bodies alone use `List<T?>` gave Go that does not compile in the program.

**Deviation:** `object : P<A?>` with the `A` of the enclosing function or class is a diagnostic, not compiled. This has nothing to do with `A?`: an object that uses any enclosing type parameter (`object : P<A>`) was Go that does not compile, since its lifted struct has no type parameters. New ticket P-550. `object : P<Int?>` works.

Goldens: `supertype_nullable_t`, `supertype_nullable_t_errors`, `supertype_nullable_t_packages` (new); `override_nullable_t_errors` (changed: the two overrides compile now, the diagnostics are at the uses with `Int`). Output equal to JVM Kotlin, in dev and prod.

Findings: P-550, P-551 (a default argument that names the type parameter of its declaration). Docs: dialect.md, ADR-0021, ADR-0045 (role `nullable`), `guide/generics.mdx`, `decisions/generics.md`, `reference/not-supported.md`, `reference/agents.mdx`.

Verification: a full `./gradlew goldenTest` (892 pass, 1 fail: `inline_lambda_param_names`, an unnecessary rename, fixed after it); then 223 related cases again in dev, all pass, and 43 sequence and nullable-type-parameter cases as `--prod`. The full run after the last compiler change is the sentinel's. `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:checkStdlib` pass; `:compiler:frontend-bridge:test` has one failure that is not from here (`ImportDiagnosticsTest`, `onTimeout in a select names onAfter`: `select` has a type parameter since P-541). `rt`: gofmt, go vet, go test pass. Docs examples compiled and run, docs site built into a scratch folder.

# P-394 · Typed non-interface argument where a Go generic infers `any` (Q945)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta) |
| Depends on | P-393 |
| Route | major |
| Spec | docs/dialect.md#generics |

## Goal
A value whose Go type is not an interface (a `Long` local, a `*Circle`, a typed constant) passed where a Go generic function's type parameter is `any` (inferred from another argument, or given explicitly in Kotlin) builds and behaves as Kotlin.

## Scope
- in: user generics (`fun <T> addTo(xs: MutableList<T>, v: T)` called as `addTo(xs, l)` / `addTo(xs, 4L)` / `addTo<Any>(xs, 1.5f)` with `xs: MutableList<Any>`); intrinsic templates that call Go package generics (`xs.add(0, l)` → `slices.Insert`, `l in xs`, `xs.indexOf(l)`, `xs.remove(l)`, `m.getOrDefault(k, l)`).
- out: constants of non-default type in `any` slots (P-393, done).

## Deliverables
- `compiler/backend/.../IrToGo.kt` (`typeArguments`) and/or `IntrinsicHoles.packageCallArgs` (P-393): pick one rule, state why
- `tests/golden/generic_any_typed_argument/` (new)

## Acceptance criteria
- [ ] every form in Q945 builds, `go vet` clean, prints Kotlin's result
- [ ] no other golden `.go` changes without a stated reason; no `any(...)` noise where Go already infers correctly
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q945 row in docs/open-questions.md lists the two fix options: keep Go type arguments in `typeArguments` when a typed argument contradicts the inferred one, or `any(x)` every typed non-interface value in package-call holes. Build failure today, not silently wrong.

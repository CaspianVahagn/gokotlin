# P-859 · `lazy` with an `object` as its value

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`lazy { object : R { .. } }` has the type that Kotlin gives the property.

## Scope
- in: the program below and its sibling forms, compared with JVM Kotlin
- in: private properties (Kotlin keeps the type of the object there), locals, a top-level property

```kotlin
interface R { fun read(): Int }
class U(val a: Int) { val t = lazy { object : R { override fun read() = a } } }
```

Now an internal error: `*rt.Lazy[*tObj1]` where `*rt.Lazy[R]` is needed. Way out: `lazy<R> { .. }`.

## Acceptance criteria
- [x] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `lazy_object_value`
- [x] A form that stays unsupported is a diagnostic with a way out
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-851 (2026-12-30), older than that work. Not silently wrong: the build stops.

## Completion note

- Date: 2026-12-31
- **Cause.** The public property has the type `Lazy<R>`, the call of `lazy` the type of the object. `ProgramGenerics.differ` did not count two `Lazy` types as different, and Go infers the type of an `rt.Lazy` from the lambda.
- **Change.** `WiderClassArguments` makes the `lazy` with the type of the place and gives its lambda that result; a private or local one keeps the type of the object. A `Lazy<Sq>` that exists is given on as `rt.NewLazy(func() Shape { return l.Get() })` (`IrToGo.lazyAdapter`), so the value is computed once. `val x: Int by lazy { throw e }` compiles.
- Goldens: `lazy_object_value`, `lazy_wider_value`, `lazy_nothing_value` (`.out` from JVM Kotlin 2.5.0).
- Changed goldens: `unit_type_argument_lists`, `unit_type_argument_lists_way_out`: a `lazy { }` of a function is made with the type of the parameter, no longer wrapped in an adapter; the output is the same.
- Findings, reported for tickets: the text of a `Lazy` (`println(l)`) is that of the Go struct (older, silently wrong; a converted `Lazy` must give the text of its source); a nullable `Lazy<T>?` has no Go type.
- Deviations: none.
- Verification: on the final code of P-857, P-862 and P-859 together: `:compiler:backend:test` 60 and `:compiler:driver:test` 361 (2 skipped), 0 failed; `:stdlib:checkStdlib` green; `goldenTest` 1333 passed, 2 failed, 0 skipped. The two are `unit_type_argument_lists` and `unit_type_argument_lists_way_out`, whose Go changed on purpose (P-859); written again and run alone they pass, the full run was not repeated. The new goldens and these two also with `--prod`. Not run: the full `goldenProdTest`, `compareJvm`, `e2eTest`, the showcase projects.

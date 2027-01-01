# P-878 · `lazyOf(x)`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.7 (proposed) |
| Depends on | P-874 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`lazyOf(3)` is a `Lazy<Int>` that has its value already.

## Scope
- in: `lazyOf` of the stdlib (Unresolved reference today); `isInitialized()` is true, the text is that of the value, `by lazyOf(x)`, a null and a wider type (`val l: Lazy<Any> = lazyOf(1)`)

## Acceptance criteria
- [x] Golden compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found in the review of P-874 (2027-01-01).

## Completion note

- Date: 2027-01-01
- `lazyOf(x)` of the stdlib is `rt.LazyOf[T](x)`: a `Lazy` whose fields `done` and `value` are set as after a run of the initialiser. The struct is the same, so the debugger view of the IntelliJ plugin shows the value.
- `val x: String? by lazyOf(null)` was an internal error: a delegate of the value type `Nothing?` is made for the type of the property now (`WiderClassArguments.lazyDelegate`).
- Goldens `lazy_of`, `lazy_of_null`.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification (P-876, P-877 and P-878 together): `compare-jvm.sh`, normal and `--prod`: the JVM output is the `.out` of each new golden. Goldens through the runner: 488 related cases (every one with an own `hashCode`, `getOrPut`, `groupBy`, `toSet`, `toMap`, `put`, `remove`, an `rt.HashMap` in its Go, a `Lazy`, an `ArrayDeque`, `binarySearch`, `Nothing` or an `Iterable`); 20 of them changed on purpose by P-876, all with the same output. The 10 new ones also with `--prod`. `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherCheck`: pass, `gokt/` is unchanged. `rt`: `gofmt`, `go vet`, `go test ./...` clean. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.

# S3-19 · Library supertypes: `Iterator`, `Iterable` of user classes (S3-11 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S3-19 (follow-up) |
| Depends on | S3-11 |
| Route | drone |
| Spec | docs/dialect.md#operators-s3-11 |

## Goal
Let a class of the user's code implement `kotlin.collections.Iterator<T>` and `Iterable<T>` and map them to Go methods (`HasNext`, `Next`, `Iterator`), so that `for (x in obj)` works for the library interfaces too (Q106).

## Scope
- in: `kotlin.collections.Iterator` and `Iterable` as supertypes of classes of the user's code: their members are the Go methods of the class (`HasNext()`, `Next()`, `Iterator()`), without a Go interface of their own, and the `for` loop over an `Iterable` user class; the `Iterable` member `iterator()` overrides the library member.
- out: generic supertypes beyond these two (S3-13); other library interfaces (`Function`, `AutoCloseable`) get their own tickets.

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/StdlibMembers.kt` – the library overrides that are known (the pattern of `compareTo` in S3-11)
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ClassCodegen.kt` – `LIBRARY_SUPERTYPES` and `supported()`
- `tests/golden/iterators.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [ ] a class implementing `Iterator<Int>` with `next()` / `hasNext()` runs in `for (x in it)` through `HasNext()` and `Next()` (golden `iterators`)
- [ ] a class implementing `Iterable<Int>` runs in `for (x in xs)` through `Iterator()` (golden `iterators`)
- [ ] `./gradlew goldenTest` green incl. the new case; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q106 (docs/open-questions.md). The name of the library method is the Go name of the member (`hasNext` is `HasNext`, as for every member); the default `forEach` and other extension functions of these interfaces are library code and need no method.

## Completion note
- Date: 2026-12-01
- Summary: `kotlin.collections.Iterator` and `Iterable` are supertypes of a class of the user's code (`LIBRARY_SUPERTYPES`). Their overrides are the Go methods `Next()`, `HasNext()` (naming by default, public members) and `Iterator()` (`StdlibMembers.overridesIterator`, accepted by `ClassCodegen.method`). The Go type of `Iterator<T>` is the rt interface `rt.Iterator[T]` (`rt/iterator.go`, `TypeMapper.iteratorType`), so `Iterable`'s `iterator()` returns it. A call of `hasNext()` / `next()` on a receiver of the library type is the Go method (`StdlibMembers.libraryIteratorName`, `IrToGo.call`). `for (x in obj)` over a class of the user's code keeps its loop shape (`ForLoopsLowering.isIteratorLoop`), and the element is an ordinary variable there (`visitBlock`). The stdlib gains `Iterator<T>.iterator()`, the identity of Kotlin's stdlib as `@GoIntrinsic("$0")` (no copy in the Go), so `for (x in it)` over an iterator works. A loop over a `val` or parameter that is an iterator uses that variable directly (`IrToGo.userIterator`).
- Deviations from ticket/spec (+ ADR link): `Iterable<T>` as a type stays the slice view of ADR-0004, so a user class that implements it is not a value of type `Iterable<T>`: the assignment is reported (`exprAs`), Q124. The ticket's Go interface for `Iterable` is therefore not generated (no `rt.Iterable`). The stdlib extension `Iterator<T>.iterator()` is an addition the ticket did not name (needed for `for (x in it)`). No ADR: rt interfaces per library type are the Q106 resolution the ticket names.
- Findings / open questions added to docs/open-questions.md: Q106 resolved (for `Iterator` and `Iterable`; `Function` and others open), Q124
- Golden changes: none to existing goldens. New goldens `iterators` (run + `.out`, in `LineCoverageTest`) and `iterators_unsupported` (diagnostic).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=iterators` (PASS, gofmt/vet clean); `./gradlew check :stdlib:checkStdlib` (goldenTest 101 passed, 0 failed; `:stdlib:checkStdlib` ran); `cd rt && go vet ./... && go test ./...` (pass, `TestIteratorLoop`).

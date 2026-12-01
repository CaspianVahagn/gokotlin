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

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result

# P-75 · Interfaces that a struct or pointer-receiver type of another package satisfies

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-60, P-64, P-65, P-66, P-68) |
| Depends on | P-66 |
| Route | scout |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendment of 2026-12-04) |

## Goal
A type of a package that the interface's package imports is a subtype of the interface also when it is a struct or satisfies it by pointer (Q381).

## Scope
- in: `bind/internal/walk/implements.go` (`implementedBy` for structs and `viaPointer`), the stub generator
- out: interfaces that Kotlin classes implement (P-46)

## Acceptance criteria
- [ ] a golden case where a struct of an imported package is passed as the interface of the importing package
- [ ] `bind` unit test
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-66 (Q381).

## Completion note
- Date: 2026-12-04
- Summary: `bind/internal/walk/implements.go` `addImplementedBy` also lists exported non-generic structs of the packages the interface's package imports whose pointer method set satisfies the interface (a stub class of a struct is the Go `*T`, so no `viaPointer` field is needed on the stub side); named non-struct types stay by value method set. `BindingCache.DATA_REVISION` 5. The stub generator needed no change (`interfacesSatisfiedBy` already turns `implementedBy` into supertypes). Example: `os.File` is a `net/http.File` (http imports os; os cannot name http.File). Golden `go_implemented_by_struct` passes a `os.File` as `http.File`; unit test `TestImplementedByStruct` (walk_test.go); bind goldens fmt.json / net_http.json updated.
- Deviations from ticket/spec (+ ADR link): none; ADR-0009 amendment of P-75/P-76/P-78.
- Findings / open questions added to docs/open-questions.md: Q381 resolved. Side effect: `fmt.Stringer` now also lists `os.ProcessState` and `reflect.Value`.
- Verification: `mise exec -- ./gradlew check` (build, goldenTest, launcherCheck, interopTest) green; `(cd bind && gofmt -l . && go vet ./... && go test ./...)` green; `./gradlew ideStubs` run.

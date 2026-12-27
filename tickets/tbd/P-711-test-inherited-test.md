# P-711 · A `@Test` inherited from a superclass does not run for the subclass

| Field | Value |
|---|---|
| Stage / WP | S8, 0.21.0-alpha |
| Depends on | P-703 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Every `@Test` that JUnit runs on the JVM runs under `gokt test`, or is a diagnostic.

## Evidence
Left by P-703 (Q331), 2026-12-27: `open class BaseT { @Test fun own() { } }; class SubT : BaseT() { @Test fun more() { } }`. JUnit 5 runs `own` for `BaseT` and again for `SubT` (with the hooks of `SubT`), gokt for `BaseT` only and says nothing. A `@Test` of an `abstract class` is Go that does not compile (`undefined: NewA`): the entry makes an instance of the abstract class.

## Scope
- in: `TestSubT_own` for an inherited (not overridden, or overridden with the annotation) `@Test` of a superclass or interface; the tests of an abstract class run for its subclasses; a file whose classes only inherit tests is a `_test.go` file (`TestLowering.hasTests`)
- out: test classes with constructor parameters, `@Test` in a generic class (diagnostics)

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin for what is fixed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
`TestLowering.classHooks` walks the fake overrides already.

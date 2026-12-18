# P-387 · Private property of an open class read through another instance (Q888)

| Field | Value |
|---|---|
| Stage / WP | post-POC (bug fix, found in P-380) |
| Depends on | — |
| Route | major (class model codegen) |
| Spec | Q888 in `docs/open-questions.md`; `GoNameRules.hasAccessorMethods`, ClassCodegen (open classes are Go interfaces, ADR-0002) |

## Goal
`open class B { private val n = 3; fun g(other: B) = other.n + n }` compiles: reading a private property of another instance of an open class reaches its struct.

## Scope
- in: reads and writes of a `private` property (any type, also a fixed-size table of P-380) through a value of the open class's interface type other than `this`.
- out: protected / internal members (already through accessors).

## Deliverables
- golden `open_class_private_other_instance` (`.kt`, `.go`, `.out`): read, write, compound assignment, a subclass instance passed as `other`.

## Acceptance criteria
- [ ] golden as above, `go vet` clean, output equal to Kotlin semantics.
- [ ] Q888 closed, CHANGELOG `### Fixed` entry.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Options: an unexported accessor method on the interface (`n_()`), or an assertion to the base struct pointer through the existing self/base link. Pick the one that stays correct for subclasses defined in another package.

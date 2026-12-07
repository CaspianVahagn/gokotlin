# P-116 · Small language / stdlib gaps from the JDK discovery: bound member references, `ArrayList.add(index, e)`, `HashSet`, `computed == nullable`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-102b (Q467) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; Q467 in docs/open-questions.md |

## Goal
The four constructs of Q467 compile to idiomatic Go (the launcher's `// Q467` workarounds are removed in P-118).

## Scope
- in:
  - a callable reference to a member function of the enclosing class (`::noRun` inside the class, `this::f`, `obj::f`): a Go method value
  - `MutableList.add(index, element)` (`ArrayList`) in the stdlib
  - `HashSet` / `hashSetOf` resolve (alias of the existing set implementation, deterministic iteration as today's sets)
  - `computed == nullable` (non-null operand first) is accepted like `nullable == computed`
- out: other gaps (P-110..P-115); removing the `// Q467` workarounds in `launcher/` (P-118)

## Deliverables
- compiler / stdlib changes, a golden case per construct (`tests/golden/<name>`)

## Acceptance criteria
- [x] goldens for each of the four constructs, `./gradlew goldenTest` green
- [x] `launcherCheck` green (launcher unchanged)
- [x] Q467 disposition updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q467 has the exact diagnostics.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-07
- Summary: (1) `ClassCodegen.memberReference`, called from `IrToGo.functionReference`: a bound reference (`this::f`, `::f` in the class, `obj::f`) is the Go method value `obj.F` (`self.F` inside an open class, so an override runs; the receiver is evaluated once), an unbound one (`Type::f`, `Iface::f`) is the method expression `(*Type).F` / `Iface.F`. Reported with a diagnostic naming the member: generic member, member extension, value-class member, `@Throws` member of another package, a P-113 directMulti member (golden `go_multi_override_unsupported` updated), and (new message) functions of the stdlib or of Go packages. (2) `MutableList.add(index, element)` is `slices.Insert`. (3) `HashSet()`, `HashSet(collection)`, `hashSetOf` (typealias of `MutableSet`). (4) `IrToGo.boxedEquality`: `computed == nullable` is `rt.EqVal(n, computed)` when the right operand cannot change (a `val`), else a function literal that is called with the computed value so that the right operand is read after the left has run.
- Deviations from ticket/spec (+ ADR link): a directMulti member reference keeps the (updated) diagnostic instead of a `rt.MakePair` wrapper; no extension / property references (reported). `LinkedHashSet` is not added (no insertion order).
- Findings / open questions added to docs/open-questions.md: none; Q467 resolved.
- Verification: `check` + `e2eTest` BUILD SUCCESSFUL (330 golden, 9 export, 16 e2e passed; `launcherCheck` ok, launcher unchanged).

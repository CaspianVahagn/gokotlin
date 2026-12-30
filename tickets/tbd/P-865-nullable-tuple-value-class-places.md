# P-865 · A nullable value class with several properties in a companion object and in an enum

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-855 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Three programs that stop the build compile.

## Scope
- in: internal error `cannot use rt.MakeOpt(Mk()) ... as *Pt`: `class C { companion object { val z: Pt? = mk(); val k = one() } }` with `value class Pt(val x: Int, val y: String)`, `fun mk(): Pt? = Pt(1, "a")`, `fun one() = 1`
- in: internal error `eAP.Ptr undefined`: `enum class E(val p: Pt?) { A(Pt(1, "a")), B(null) }`, `println(E.A.p)`
- in: `Level.MID::compareTo` of an enum is refused with "it has no Go name", without a way out

## Acceptance criteria
- [ ] goldens for the three programs and their sibling forms
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-855 and P-856 (2026-12-30), older than that work.

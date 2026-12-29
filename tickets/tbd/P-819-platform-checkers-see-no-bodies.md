# P-819 · Wrong classes inside a function body are accepted

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.1 |
| Depends on | P-810 |
| Route | major |
| Spec | docs/spec/03-frontend.md, comment of P-155 in `Session.kt` |

## Goal
Kotlin's checks of the kind `Platform` also cover declarations inside function bodies.

## Scope
- in: these compile and run, the JVM refuses them (also in 0.21.0-alpha, checked on 2026-12-29 with the released `gokt`):
  - `val o = object : A { }` in a function, where an abstract member of `A` is missing
  - an anonymous object in a function that overrides a `final` member; a call through the supertype then runs the new member
  - a local class in a function that hides a member of its supertype without `override`
- in: which other checkers of the kind `Platform` are missing for bodies; a list with a decision for each
- out: running all of them before fir2ir without a check: P-155 says that this changes how fir2ir links calls to members of Go stubs

## Acceptance criteria
- [ ] The three programs are refused with the message and place of kotlinc (goldens)
- [ ] No new message in the nine showcase projects and in `goldenTest`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Cause: fir2ir drops the function bodies, and these checkers run after it.
- Options: more of them in `UserCheckers` (P-810 did it for the two of context parameters), or a second pass over the FIR before fir2ir.

## Completion note

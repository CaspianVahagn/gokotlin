# P-895 · A companion as a value of its interface ignores its own `toString`, `equals` and `hashCode`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.10 (proposed) |
| Depends on | P-887 |
| Route | scout |
| Spec | docs/dialect.md (Objects and companions), P-21 |

## Goal
A companion that is given as a value of its interface prints, compares and hashes as on the JVM.

## Scope
- in: **silently wrong**: `interface I`, `class K { companion object : I { override fun toString() = "cK" } }`, `val i: I = K`: `println(i)`, `"$i"`, `i.toString()` and `println(listOf<I>(K))` print `cK` on the JVM and `{}` here
- in: **silently wrong**: an `equals` that the companion overrides is not called: `i == other` compares the Go values
- in: **fails at run time**: `hashSetOf<I>(K)`, `s.add(K)` with a hash set, `HashMap<I, Int>()[K] = 1`: "hashCode of a value of type main.kCompanionType is not supported (Q107)". An `object` in the same place works
- in: without an override the text is the JVM's `K$Companion@<hash>`, which no program can rely on: any text that names the class will do, `{}` does not
- out: the companion as a value of its own type (P-890); `K.toString()` and `K.hashCode()` with the companion as the receiver, which are refused or right today

## Deliverables
- the type `kCompanionType` (P-21) gets the methods that the type of an `object` has

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] A companion that overrides none of the three and is in no hashed collection keeps its Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the review of P-887 (2027-01-02), older than that work (0.22.8-alpha too).

# P-802 · `value object`, `sealed value class` and `abstract value class`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | ADR-0055, P-347; research note of P-514 |

## Goal
The remaining forms of the full value classes of Kotlin 2.5 work, or are refused with a message that fits.

## Scope
- in: `value object`: the message on 2.5 is "value class Empty without a property", wrong for an object; it can be lowered as a plain `object` (small)
- in: `sealed value class` with subclasses: a Go interface for the base, struct values for the subclasses, the base `init` as a function that each constructor calls first; the rules for keys and equality as for a sealed interface (medium)
- in: `abstract value class`: the same with an open set of subclasses; decide on map keys
- out: `copy vars` (not in 2.5)

## Deliverables
- ADR-0055 amendment, goldens, docs

## Acceptance criteria
- [ ] Output equals JVM Kotlin 2.5.0 with `-Xfull-value-classes`, normal and `--prod`
- [ ] The cost through the base is documented: one allocation for each value, as for a class
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).
- Experimental in Kotlin. A sealed interface with value classes does the same today, so `value object` first; the owner decides about the rest.

## Completion note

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
- in: `sealed value class`, `abstract value class`: check that the message names the sealed interface with an example
- out: support for these two (decision below); `copy vars` (not in 2.5)

## Decision (owner, 2026-12-29)
`value object` is supported. `sealed value class` and `abstract value class` stay refused: gokotlin is a dialect, the form is experimental in Kotlin, and through the base type it would need an allocation for most values. The message names the way out, a sealed interface with value classes. Entry in the Won't fix list of `CHANGELOG.md`, amendment of ADR-0055.

## Deliverables
- ADR-0055 amendment, goldens, docs

## Acceptance criteria
- [ ] Output equals JVM Kotlin 2.5.0 with `-Xfull-value-classes`, normal and `--prod`
- [ ] The docs show the sealed interface as the replacement
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).
- Experimental in Kotlin. A sealed interface with value classes does the same today, so only `value object` is added.

## Completion note

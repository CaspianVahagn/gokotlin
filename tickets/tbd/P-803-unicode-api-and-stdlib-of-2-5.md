# P-803 · The missing part of `kotlin.text.unicode` and the new stdlib functions of Kotlin 2.5

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | scout |
| Spec | ADR-0061 |

## Goal
Source written for the Unicode API of Kotlin 2.5 compiles where its meaning is the same here.

## Scope
- in: `category` with `CharCategory`, `isDefined`, `isTitleCase`, `titlecaseCodePoint`, `titlecase`, `CodePointRange.EMPTY`, `CodePointProgression`
- in: `codePointIterator` in both directions, the `StringBuilder` and `CharArray` forms; indexes are bytes for text (ADR-0061), propose what they are for a `CharArray`
- in: `ifOrNull`, `onTrue`, `onFalse`, `TAU`, `Uuid.generateV4` / `generateV7`, `Sequence.of`: take or leave each with a reason
- out: `size`, `isBasic`, `isSupplementary`, surrogates, `directionality`: they count UTF-16 units or have no Go counterpart, and stay a compile error; graphemes are ours (`gokotlin.text`) and complete

## Deliverables
- `stdlib/src/kotlin/text/unicode/`, goldens, docs

## Acceptance criteria
- [ ] Each function equals JVM 2.5.0 on ASCII, German, Chinese and emoji text, except for the documented byte indexes
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).
- Experimental in Kotlin: every use needs `@OptIn(ExperimentalUnicodeApi::class)`, there and here.

## Completion note

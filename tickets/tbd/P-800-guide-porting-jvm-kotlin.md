# P-800 · Docs: a page for porting code from JVM Kotlin

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-794, P-798 |
| Route | drone |
| Spec | docs/dialect.md, `../gokotlinDocs` |

## Goal
Somebody who brings existing Kotlin code finds all silent differences on one page, with what to write instead.

## Scope
- in: a page with one row per difference: 64-bit `Int` (hashes, `shl`), `length` and indexes in bytes, `substring` through a character, `uppercase`, order of `mapOf`, a `MutableList` kept as `List`, removing from a list inside its loop
- in: each with JVM output, our output, the way out and the link to the rule; most are documented already, but spread over several pages
- in: what costs more than it looks: exceptions for ordinary control flow (the review measured about 1.2 µs each), a function call that stops the fusion of a chain, `copy()` of a data class in a hot loop
- in: links from the start page and the agent reference; the missing `/gokotlin/favicon.svg` of the site
- out: new behaviour

## Deliverables
- `../gokotlinDocs/src/content/docs/guide/` – the page; the site built

## Acceptance criteria
- [ ] Every example was run on the JVM and with gokt
- [ ] No ticket numbers on the page
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).

## Completion note

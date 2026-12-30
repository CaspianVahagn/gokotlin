# P-798 · `uppercase()` and `lowercase()` follow Go: `ß`, `İ`, the final sigma are not documented

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | ADR-0059, docs/dialect.md (strings) |

## Goal
The differences between `uppercase()` / `lowercase()` and Kotlin are written down where a developer looks.

## Scope
- in: `"Grüße".uppercase()` is `GRÜßE` (Kotlin: `GRÜSSE`), ligatures such as `ﬁ` stay, `"İ".lowercase()` is one letter, `"ΟΔΟΣ".lowercase()` ends in `σ` (Kotlin: `ς`); run each against JVM Kotlin and take its real output
- in: ADR-0059 point 1 applies: the functions are Go's `strings.ToUpper` / `ToLower`, so Go wins and `docs/dialect.md` names the difference
- in: guide `strings.mdx`, the agent reference; a golden that holds the present result
- out: a change of the result; if a full mapping is wanted, that is an owner decision

## Deliverables
- `docs/dialect.md`, docs site, golden `case_of_special_letters`

## Acceptance criteria
- [ ] Every row of the new text is backed by the golden and a run on the JVM
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28). Reproduced with 0.21.0-alpha.

## Completion note
- Date: 2026-12-31
- `docs/dialect.md` ("Upper and lower case"), the strings guide and the agent reference name the differences; golden `case_of_special_letters` holds the results and the JVM's text in comments. No change of behaviour.
- Run on the JVM (Kotlin 2.5.0) and with gokt, normal and `--prod`: the rows that differ are `ß`, the ligatures, `ŉ ǰ ΐ և`, `Char.uppercase()` of `ﬁ`, `İ` in `String.lowercase()` and the final sigma. The same: `Char.uppercase()` of `ß`, `Char.lowercase()` of `İ`, `uppercaseChar()`, `lowercaseChar()`, `ignoreCase`.
- Verification: `compare-jvm.sh` on the golden (differences as documented), `goldenTest -Pcase=case_of_special_letters` passed, `gofmt -l` empty. The full gate was not run.

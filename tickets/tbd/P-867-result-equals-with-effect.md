# P-867 · `==` of two `Result`s whose exception has an `equals` with an effect

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-861 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
The evaluation order counts the `equals`, `hashCode` and `toString` of the exception in a failed `Result`.

## Scope
- in: **silently wrong**, very rare: `"$xs ${if (r == q) { val z = xs.size; z } else 0} $xs"` prints `[0, 1] 2 [0, 1]`, Kotlin prints `[0] 2 [0, 1]`, when the `equals` of the exception writes to `xs`. `MemberEffects.of` counts only the type argument of a `Result`. The same fix as for `ChannelResult` in P-861
- in: `mutableSetOf(x)` calls `hashCode()` of its element twice, the JVM once (shows only when `hashCode` has an effect)

## Acceptance criteria
- [ ] golden, the output of the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-861 (2026-12-30), older than that work.

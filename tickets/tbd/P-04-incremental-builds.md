# P-04 · Incremental builds and compile performance

| Field | Value |
|---|---|
| Stage / WP | S8 (plan) |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/open-questions.md (Q23 Q27 Q28 Q36) |

## Goal
Avoid re-analysing the stdlib per compilation, cache build outputs, key the binding cache on the environment, and print only user diagnostics.

# P-05 · CI and Go version matrix

| Field | Value |
|---|---|
| Stage / WP | S9 (plan) |
| Depends on | R-01 |
| Route | drone |
| Spec | docs/open-questions.md (Q2 Q17) |

## Goal
Add a **Woodpecker CI** pipeline (`.woodpecker/*.yaml`, the owner's self-hosted Raspberry Pis, linux/arm64; no GitHub Actions, ADR-0022) running the local gate, and a Go minor-version matrix with the binding goldens regenerated per version.

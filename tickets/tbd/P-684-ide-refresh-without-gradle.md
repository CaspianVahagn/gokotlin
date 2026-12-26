# P-684 · IntelliJ plugin: refresh of a module without Gradle

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | P-683, P-653 |
| Route | scout |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
A change of `gokt.yaml`, `go.mod` or an `import go.*` updates the stubs and the module, in the queue and under the memory limit of P-464, without Gradle.

## Scope
- in: the triggers, one run at a time, failures as one message
- out: detection and setup (P-683)

## Acceptance criteria
- [ ] The fourth criterion of P-465: a new `import go.*` resolves after saving, without a manual step; no Gradle process (test)
- [ ] Definition of Done (CLAUDE.md) satisfied

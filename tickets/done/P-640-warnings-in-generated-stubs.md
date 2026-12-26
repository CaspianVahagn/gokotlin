# P-640 · Warnings about parameter names in generated binding files

| Field | Value |
|---|---|
| Stage / WP | S5 (interop), 0.20.0-alpha |
| Depends on | P-540 |
| Route | sentinel |
| Spec | ADR-0066 |

## Goal
A build does not print warnings for files that `gokt` generates.

## Evidence (trial build of gokt-mqqt with master b157abe4, 2026-12-26)
33 times `build/gokt/bindings/go/github.com/eclipse/paho.golang/packets.kt:51:33: warning: The corresponding parameter in the supertype 'Packet' is named 'w'`. Since P-540 a Go class is a subtype of the Go interfaces it implements, and Go does not compare parameter names.

## Completion note
- Date: 2026-12-26
- Summary: the stub files suppress `PARAMETER_NAME_CHANGED_ON_OVERRIDE` and `DIFFERENT_NAMES_FOR_THE_SAME_PARAMETER_IN_SUPERTYPES` (`STUB_FILE_SUPPRESS`). The program's own overrides still get the warning.
- Verification: `gokt test` of gokt-mqqt prints no warning of a generated file; full golden run of 0.20.0-alpha

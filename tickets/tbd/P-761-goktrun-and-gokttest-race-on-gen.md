# P-761 · **Silently wrong.** `./gradlew goktRun goktTest` in one call: the tests may not run, and the build is green

| Field | Value |
|---|---|
| Stage / WP | S8 (Gradle plugin), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0026-*, docs/ide.md |

## Goal
Tasks of one project that write or read the same `gen/` never overlap, in any combination and order of tasks in one Gradle call.

## Evidence
Found by the docs check of 2026-12-27 in a workspace (configuration cache on, as `gokt init` sets it). `goktRun` rebuilds `gen/` without tests while `goktTest` uses it.

```
gokt init ws --workspace --local-rt <tree>/rt
cd ws; gokt add lib core; gokt add app api --uses core; gokt add app tool
rm -rf */gen; ./gradlew goktRun goktTest --continue      # several times
```

Expected `ok .../api/gen/cmd/api` every time. In 2 of 6 runs `? example.com/gws/api/gen/cmd/api [no test files]` with `BUILD SUCCESSFUL`; once `open gen/cmd/api/MainTest_test.go: no such file or directory`, `BUILD FAILED`. `goktTest` alone is right; a single project passed 6 of 6, which proves nothing. Not known whether 0.20.0-alpha does the same.

## Scope
- in: all tasks of the plugin that share `gen/` (`goktBuild`, `goktRun`, `goktTest`, `goktSync`, `goktExport`, ...), also of a project that others use as a library; the configuration cache and `--parallel`; the same question for two `gokt` commands started beside each other (at least: say what happens)
- in: a `goktTest` that finds no test files although the project has test sources is an error, not a green build
- out: speed

## Acceptance criteria
- [ ] TestKit test that fails without the fix; the repro above 10 of 10
- [ ] Checked whether 0.20.0-alpha has it (release notes)
- [ ] Definition of Done (CLAUDE.md) satisfied

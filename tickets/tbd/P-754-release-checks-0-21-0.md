# P-754 · Checks before the release of 0.21.0-alpha

| Field | Value |
|---|---|
| Stage / WP | S9, 0.21.0-alpha |
| Depends on | all open tickets except P-514 |
| Route | sentinel |
| Spec | docs/release.md |

## Goal
0.21.0-alpha is ready for the owner to push and release.

## Scope
- [ ] `tickets-check` without problems; docs done (P-753)
- [ ] Showcase projects built and tested with the snapshot: genki, goktmark, realworld, mqtt, nats, eva-monitor, gokt-physics, ray-trace, 3d-transform
- [ ] Bench against 0.20.0-alpha on an idle machine, within ±0.05. Look at goktmark (one byte in classes without fields, P-728), generic `Double` comparisons, `HashMap` / `HashSet` (about 3 of 620 instructions more after P-712)
- [ ] Full gate: unit tests, `goldenTest`, `goldenProdTest`, `e2eTest`, `launcherCheck`, Gradle plugin check, IntelliJ plugin check, `checkStdlib`, `rt` and `bind`, `leakTest`, `releaseDryRun`
- [ ] Release notes name: exported Go names `Close_None` / `CompareTo_P` are now `Close` / `CompareTo` in rare cases (P-697); a final class without fields is one byte (P-728)
- [ ] Version, CHANGELOG, merge into local `master`
- [ ] Owner decides on won't fix: Q738, Q824, Q214 (`iterator { }`), Q646 (`asReversed`), Q273, Q77; and confirms the entry `Q44 (rest)` (P-700: a range limit `Long.MAX_VALUE` that only a caller passes). Decided 2026-12-27: Q1440 won't fix
- out: push, tag, release, publishing the docs (owner)

## Evidence
Full run at `053be0a3`, 2026-12-27: unit tests pass; `goldenTest` 1103 pass, 2 fail (both test files, fixed: see P-712 and P-724); `goldenProdTest` 1090 pass, 0 fail, 15 skipped by rule.

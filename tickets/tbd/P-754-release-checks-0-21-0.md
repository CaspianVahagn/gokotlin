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
- [x] `tickets-check` without problems; docs done (P-753)
- [x] Showcase projects built and tested with the snapshot: genki, goktmark, realworld, mqtt, nats, eva-monitor, gokt-physics, ray-trace, 3d-transform
- [x] Bench against 0.20.0-alpha on an idle machine, within ±0.05. Look at goktmark (one byte in classes without fields, P-728), generic `Double` comparisons, `HashMap` / `HashSet` (about 3 of 620 instructions more after P-712)
- [ ] Full gate: unit tests, `goldenTest`, `goldenProdTest`, `e2eTest`, `launcherCheck`, Gradle plugin check, IntelliJ plugin check, `checkStdlib`, `rt` and `bind`, `leakTest`, `releaseDryRun`
- [x] Release notes name: exported Go names `Close_None` / `CompareTo_P` are now `Close` / `CompareTo` in rare cases (P-697); a final class without fields is one byte (P-728)
- [ ] Version, CHANGELOG, merge into local `master`
- [x] Owner decides on won't fix: done 2026-12-27 / 28. Won't fix: Q1440, Q1475, Q738, Q214 (`iterator { }`), Q646 (`asReversed`), Q77, `Q44 (rest)`. Q273 is P-787, after 0.21.0. Q824: only the message
- out: push, tag, release, publishing the docs (owner)

## Evidence
Full run at `053be0a3`, 2026-12-27: unit tests pass; `goldenTest` 1103 pass, 2 fail (both test files, fixed: see P-712 and P-724); `goldenProdTest` 1090 pass, 0 fail, 15 skipped by rule.

Full run at `183babba`, 2026-12-28: `goldenTest` 1194 pass, `goldenProdTest` 1179 pass, 15 skipped by rule, `e2eTest` 48 pass; unit tests, `launcherCheck`, `checkStdlib`, `rt` and `bind` pass. genki and the nine showcase projects build and pass their tests; the generated Go of the showcase projects is the one that was there before the last fixes. Acceptance data of the five ports against their originals: all cases pass, the differences are documented.
Left to the release pipeline, which the owner starts: Gradle plugin check, IntelliJ plugin tests, `leakTest`, `releaseDryRun`, the version numbers.

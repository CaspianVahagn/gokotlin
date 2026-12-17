# Handoff 2026-12-17: Pair follow-ups (P-366, P-363) and P-368 perf tickets (P-369..P-373): done

Status: **done**. All tickets are merged, gated and committed on master. The original stopped-mid-work state of this note is in git history (1071dcfd).

## Commits

| Commit | Content |
|---|---|
| 4ea1c780 | P-363 (`@Throws` Pair/Triple result is `(A, B, error)`, breaking for Go callers), P-366 (`var` / `if` / `when` destructuring without a pair), fix of a P-349 miscompile (an elvis jump reading an outer variable named like a component); Q869, ticket P-375 (Q868) |
| 011eacb0 | P-369..P-373 (inlinable casts, `rt.NotNilIface` / `NotNilPtr`, inlinable `rt.Must`, smart cast with `else` binds once, bridge `defer rt.CatchGo(&err)`), launcher regenerated; Q880, Q881 |
| 1be9a2be | docs site rebuilt (gokotlinDocs c29b4a9: `guide/data-classes`, `interop/export-to-go`, `reference/agents`) |
| 64b20dd7 | ticket P-376, Q882 |
| 41bf630a | P-376 (`GoSumCompletionTest` hermetic: rt from a `file://` proxy of the checkout), Q883 |

The tree copies `../gokotlin-P366`, `../gokotlin-P369` and the `*-wip.patch` backups are no longer needed.

## Gate (2026-12-17, all green)

`./gradlew check` (620 goldens, `launcherCheck`), `:stdlib:checkStdlib :cli:test e2eTest` (34/34, none skipped), `interopTest` (9/9), `-p gradle-plugin check`, rt `gofmt` / `vet` / `test -race`, bind. goktmark and gokt-realword built with the tree compiler (`-modfile` with a replace to the tree's rt): gofmt / vet clean, goktmark parity 2134/0, gokt-realword parity equal to the v0.11.0-alpha binary. Both samples' `gen/` restored to the released build afterwards.

Trap: the Go module cache had been cleaned. That showed as 3 e2e SKIPs and a `launcherCheck` failure (`rt@v0.7.0-alpha`, fixed for good by P-376); the missing modules were downloaded and the runs repeated.

## Benchmark (idle machine, v0.11.0-alpha and tree binaries in the same window, order A B B A)

| Measure | v0.11.0-alpha | tree |
|---|---:|---:|
| goktmark `_data.md`, gokotlin / Go | 0.76 | 0.87 (ns/op -12.0 %) |
| goktmark README `-gfm` | 0.75 | 0.83 (ns/op -13.1 %) |
| gokt-realword articles / article / login rps | 0.96 / 1.03 / 1.27 | 0.95 / 1.04 / 1.32 (noise) |

goktmark allocs/op unchanged (10828, 5903). Raw numbers in each sample's untracked `results/p369/`.

## Open

- Q882 (owner): `x!!` of a Kotlin interface no longer rejects a typed nil pointer passed in from Go.
- Q880 (interface cast targets still call `runtime.assertE2I2`), Q881 (smart cast of another object's `val` property), Q883 (launcher test temp dirs never removed).
- Not checked: `-cpuprofile` of goktmark for absence of `assertE2I2` / `reflect` (P-369, P-371 criteria; partly answered by Q880).
- P-374 (measure first, won't fix if no gain), P-375 (Go twin with several results).
- Release: the docs site is published into `documentation-static/` but not pushed to gh-pages (`scripts/publish-docs.sh`, owner).
- Older items unchanged: P-268, P-310 phase 2, P-350, P-338, P-198a, Q853, P-255, P-311, P-136, S8-16, P-89, P-95, Q865 (closable with the GM-09 numbers), the P-368 owner decisions (fixed-size arrays, non-null `ByteArray` parameter prologue).
- Next free numbers: P-377, Q884.

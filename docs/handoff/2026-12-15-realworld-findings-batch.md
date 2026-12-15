# Handoff 2026-12-15: gokt-realword findings batch (P-313 split, P-314..P-321)

## State
- P-313 (gokt-realword findings RW-01..RW-16) split into P-314..P-320; RW-10 appended to P-310. P-313 stays open as the index of the RW items.
- Done and committed on `master` (not pushed), one commit per ticket (cherry-picked from agent tree copies), plus two golden fixups where P-318's non-null `GoError.message` met goldens written in parallel:

| Ticket | Commit | What |
|---|---|---|
| split | d9ce7e07 | P-314..P-320 created |
| P-318 | f9aeb0bd | `"$sb"`, `e.toString()`, `MutableSet.addAll/removeAll/retainAll` (Unit, Q780), times-import hint (Q781), non-null `GoError.message` |
| P-314 | f268bb54 | lambda for a named func type with `(T, error)` results (`jwt.Keyfunc`), `rt.CaughtValue`; Q782, Q783 |
| fixup | 5936a5b7 | `go_func_type_value_error` golden |
| P-319 | 0044ec4d | warning on a non-null class `var` of a json-tagged class; `Handler.wrap`; `r.json` vs Decoder docs |
| P-315 | 3b13bbb3 | override of a checked Go interface result may be `T?` (frontend filter `NilableResultOverride`); `io.Discard`, `net.Listener.Addr` non-null; ADR-0048 amendment; Q784 |
| fixup | f8d8f00d | `go_iface_nil_result` golden |
| P-317 | afdf4e47 | `: Exception(<expr>)`; non-capturing local classes lifted (`LocalClassLowering`); Q785; also contains the P-318 CHANGELOG line and ticket P-321 |
| P-316 | 6a5bbfac | `x[k]`, `x[k] = v`, `in`, `remove`, `size`, `for ((k, v) in x)` on Go defined map types; index/size/for on defined slice types; Q787..Q789; ticket P-322 |
| P-320 + P-321 | dc124792 | built-in non-null symbols trusted (no `rt.NonNil`; ADR-0048 amendment P-320), `*&` folded, KDoc `//line` above the comment, one copy for a spread into `...any`; enum secondary constructor with computed `this(...)` runs the primary's `init`; Q790..Q792 |
| ticket | 3e8be044 | P-323 (enum entry arguments that need statements, Q792) |

- New open tickets (not needed for gokt-realword): P-322 (cast a Go interface value to a Go class, `token.claims as MapClaims`), P-323 (enum entry arguments that need statements).

## Verification done
- `./gradlew goldenTest` after every merge; final: 548/548.
- Full gate after the batch: `./gradlew check :stdlib:checkStdlib e2eTest --continue` green (golden 548, interop 9, e2e 34, launcherCheck), 12 min.
- **Not done (owner stopped it):** `./gradlew -p gradle-plugin check` (was running, stopped), `releaseDryRun` / `leakTest` (not started).

## Uncommitted
- `documentation-static/` in this repo: output of a mid-batch `pnpm run publish` (P-314/P-318 only). Stale: overwrite with a fresh publish, do not commit as is.
- `../gokotlinDocs`: docs-site source edits of P-314..P-321 (18 files), not committed, **not published**. Next: `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)`, check the examples, commit both repos.

## gokt-realword (`../gokotlin/gokt-realword`, own git repo, not pushed)
- f689e56 state before the fixes (sane `.gitignore`: no gen/, build/, reference vendor/, raw parity output).
- 660135b build against the snapshot; ce35000 JWT via `parseWithClaims` + `MapClaims` (line-for-line upstream, hand-written verify removed, token without `exp` valid again); a01dece other workarounds removed; 988a3d1 README/results; ad69f07 JwtTest pins the HMAC-only Keyfunc guard (RS256/ES256, mutation-checked).
- Builds against the unreleased compiler snapshot `../gokt-snapshot/` (`gokt-native`, `gokt/` = `GOKT_JVM_HOME`, `rt/` via a go.mod `replace`), built from dc124792 (P-320 + P-321 merged). README section "Building (unreleased compiler)". Drop the replace after the next release.
- Verified by the sentinel: 97 tests (`-count=1`), parity 149 requests identical, gofmt/vet clean, no compiler warnings.
- **Throughput numbers in `results/throughput.txt` and the README are invalid**: measured while the full gate and other agents ran (load average > 20). Re-run `scripts/bench.sh` on an idle machine (no Gradle, no agents; IntelliJ and the baloo file indexer were also using CPU on 2026-12-15) and update README + results, then commit.
- Still open there (by design / other tickets): RW-10 (P-310), RW-11 (docs only, request bodies stay `private`), RW-14 decoder (docs only, port keeps `body!!.jsonDecoder().decode`), `*time.Time` properties (Q790), `rt.NonNil` on `listener.Addr()` (kept by P-320's rule for interface methods).

## Process rules learned this session (in memory)
- Only `goldenTest` between merged tickets; the full gate once at the end of a batch.
- Edit docs-site sources per ticket, `pnpm run publish` once at the end (a mid-batch publish disturbed a running agent).
- Benchmarks only on an idle machine, never in parallel with gates or agents.
- Agent tree copies: `../gokotlin-P314`, `-P315`, `-P316`, `-P317`, `-P319`, `-P320` (all merged; can be deleted, ~1 GB each).

## Next steps
1. Idle machine: realworld `scripts/bench.sh` (2-3 runs), update README/results, commit in gokt-realword.
2. `./gradlew -p gradle-plugin check`, optionally `releaseDryRun`.
3. Publish docs once, commit `documentation-static/` here and the sources in `../gokotlinDocs`.
4. Close P-313 when the owner agrees (all RW items have a fix, a doc or a ticket); delete the tree copies.

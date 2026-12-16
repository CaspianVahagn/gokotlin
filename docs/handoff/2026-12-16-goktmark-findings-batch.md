# Handoff 2026-12-16: goktmark port, MK findings batch (P-324..P-341), release planning

## State

- **Release v0.9.0-alpha** is out (owner script, 2026-12-15; tag on 7bd69db5). gokt-realword and goktmark build against it (no snapshot `replace` any more).
- **gokotlin `master`** (not pushed), 13 commits after `v0.9.0-alpha`, one per ticket plus ticket/bookkeeping commits:

| Ticket | Commit | What |
|---|---|---|
| tickets | 23ac1032, ee6d264c | P-324 (index) .. P-338 from goktmark MK-01..MK-32 |
| P-325 | a27b3db6 | **silently wrong** fixed: empty `vararg` is an empty array, never null (MK-17); Q793 |
| P-326 | 1d9c0752 | compile time linear for long `\|\|` / `&&` / range `when` chains (MK-03; 24 operands 35 s → 0.8 s) |
| P-327 | ab0d52b7 | value class over an interface / class / nullable type compiles (one-field struct); inline receiver DSL over it makes no value (MK-26); `==` of value classes over collections; Q794 |
| tickets | 27fdf1a6 | P-339 (Q794), P-340 (Q793) |
| P-339 | 0c00e03b | **silently wrong** fixed: a same-named local no longer hides the receiver of an inline receiver lambda; Q795 → P-336 |
| P-328 | 8438d409 | valid Go for `var n = n` (reuse / `n_1`), unread inline args, `protected` exported in multi-package output (MK-05, MK-12, MK-11; ADR-0030 amendment) |
| P-329 | c263519f | Kotlin implementation of a Go interface method throwing `GoError` gives Go the Go error itself (`io.EOF`), `rt.TryImpl*` (MK-18; ADR-0038 amendment); Q796..Q798 |
| ticket | b2fb7776 | P-341 (Q798) |
| P-340 | 724ecfff | **silently wrong** fixed: nil slice / map from Go stays non-null when widened (`rt.OrEmpty`, `rt.OrEmptyMap`; ADR-0019 amendment); Q799 |
| launcher | e2efafd8 | `gokt/` regenerated (P-328 flattened blocks, P-340) |

## Verification done (on e2efafd8's code)

- `./gradlew check :stdlib:checkStdlib e2eTest --continue`: golden 558/558, interop 9/9, e2e 34/34; `launcherCheck` failed only because `gokt/` was stale → regenerated (e2efafd8), `./gradlew launcherCheck` green.
- `./gradlew -p gradle-plugin check` green; `rt` gofmt + vet + `go test -race`; `bind` vet + test green.
- Not run: `releaseDryRun` (run it before the next release), IntelliJ plugin build.

## Not done (next session, in this order)

1. **Docs site** for P-325, P-327, P-328, P-329, P-339, P-340 (sources in `../gokotlinDocs`, none edited yet). The agents listed the pages; the full lists are in the ticket completion notes (`tickets/done/P-3xx-*.md`). Summary:
   - `guide/functions-and-lambdas.mdx` (vararg: empty is never null, P-325; unread inline arguments, P-328), `guide/null-safety.mdx` (P-325, P-340), `decisions/nullability.mdx` (P-325, P-340, ADR-0019 amendment)
   - `guide/sealed-and-enums.mdx` "Value classes" (one-field struct, DSL without a value, `==` via Equals; P-327), `reference/not-supported.md` (value class limits)
   - `decisions/classes-and-inheritance.mdx`, `decisions/names-and-visibility.mdx`, `reference/dialect-rules.md` D22 row, `start/project-layout.mdx`, `interop/export-to-go.mdx` (`// protected` mark), `guide/basics.mdx` (shadowed locals, `_ = h`) (P-328)
   - `interop/go-interfaces.mdx` (`rt.TryImpl`, a Kotlin `io.Reader` ending with `throw eof!!`; P-329), `interop/calling-go.mdx`, `interop/bindings.mdx` rule 2 (P-340)
   - `guide/scope-functions.mdx` (receiver copied when a same-named local hides it; P-339)
   - `reference/agents.mdx`: one row each for P-325, P-327, P-328, P-329, P-340
   - verify new examples by running them, `pnpm run examples` (generated Go changed: P-325, P-328, P-329, P-340 touch common shapes), then `NODE_USE_SYSTEM_CA=1 pnpm run publish`, commit both repos.
2. **Owner decision Q796:** a thrown `GoError` in a P-287 single-`error` lambda (`rt.Caught`, e.g. `fs.WalkDir` with `throw skipDir!!`) still returns the wrapper, while members (P-329) and `(T, error)` lambdas (P-314) unwrap it. Agent recommends unwrapping in `rt.Caught` too (then `throw skipDir!!` skips as in Go). Small change once decided.
3. **Tickets**, priority order (index `tickets/README.md` section "goktmark findings"):

| next | ticket | route | note |
|---|---|---|---|
| 1 | P-341 | major | **silently wrong**: Go `(n, error)` drops `n` (`gzip` `Read` → `(11, EOF)`). The last open silently-wrong item of this batch |
| 2 | P-330 | scout | `rt` links `net/http` into every program (+2.2 MiB stripped); move the HTTP client support into a subpackage |
| 3 | P-331 | major | **blocks goktmark**: `!!` on slices boxes into `any`, `Pair` results of inline functions escape |
| 4 | P-332 | research → major | **blocks goktmark**: struct values / multiple results; ADR first, implementation tickets from it (Q790) |
| 5 | P-335 | scout | stdlib gaps over primitive arrays and maps |
| 6 | P-334 | major | `write` on an interface extending `io.Writer`, generic collection cast, named-parameter function types |
| 7 | P-333 | scout + ADR-0053 amendment | zero-copy read-only bytes ↔ string, byte builder |
| 8 | P-337 | major | readable Go (MK-27..MK-32) |
| 9 | P-336 | scout | naming clashes, `@Suppress` targets, Q795 |
| 10 | P-338 | research | allocations, leak patterns, `-gcflags=-m`, pprof, `ohmygo audit` (read-only; never `ohmygo install` / `hooks install`) |

   Open questions from this batch: Q796 (decision above), Q797 (`GoError` into a Go `any` is the wrapper: `"...: GoError: EOF"` text), Q799 (nil slices that reach Kotlin other than as a call result / field / package variable: lambda parameters Go calls, `[][]byte` elements, `json.Unmarshal` into non-null list properties). Q797 and Q799 need tickets when picked up.

## goktmark (`~/development/gokotlin/goktmark`, own git repo, not pushed)

- Done: GM-01 .. GM-06 (c9baec7, then ee301b1 = v0.9.0-alpha). Spec 652/652, parity 2120 outputs / 0 diffs, `markdown { }` configuration DSL, README sections "DSL" and "Idiomatic Kotlin", findings MK-01..MK-32 each with a gokotlin ticket.
- Smoke numbers (not for the record, load average ~5): `_data.md` 38.9k allocs/op vs upstream 10.6k, ~7.3 ms vs ~3.9 ms; README `-gfm` 21.7k vs 5.9k, ~3.0 ms vs 2.0 ms. Binary 5.1 MiB stripped vs 2.8 MiB (MK-24 / P-330).
- **Optimize goktmark, in this order:**
  1. After the next gokotlin release (or against a snapshot like gokt-realword did): remove the workarounds of the fixed findings at every `// MK-nn` site and set their README rows to `fixed in <version>/P-3xx, workaround removed`:
     - MK-03 (P-326): `util/UtilCjk.kt` range tables → upstream's `||` chains / `switch` (the P-326 agent compiled goldmark's real `EastAsianWidth`, 228 conditions, in 10 s total).
     - MK-05 (P-328): `text/Reader.kt` `var left = n` → `var n = n`.
     - MK-11 (P-328): `renderer/Renderer.kt` member back to `protected`.
     - MK-12 (P-328): nothing left in code; mark fixed.
     - MK-17 (P-325): `parser/Parser.kt` nullable `ppOpts` back to upstream's shape.
     - MK-18 (P-329): `HtmlTest.kt` `ReaderOnly` Kotlin reader back.
     - MK-26 (P-327): the nesting HTML DSL is now possible: the README "DSL" section shows the intended shape (footnote reference and 3 other leaf renderers); the generated Go must stay plain `w.WriteString` calls (P-327's golden `value_class_over_interface` proves the form). Inline members without lambda parameters need `@Suppress("NOTHING_TO_INLINE")`.
     - re-run `scripts/build.sh`, `gokt test`, `scripts/parity.sh` (0 diffs), `./scripts-loc.sh`; update README LOC/DSL sections.
  2. After P-330: binary size row; after P-331 / P-332: drop `IntPair` / `RuneResult` / start-stop ints where the fix allows, measure allocs/op (`-bench 20` smoke before/after).
  3. **Final bench** (`scripts/bench.sh`, 3 runs) only on an idle machine (no Gradle, no agents), after step 1 at least, ideally after P-331; fill the README throughput section like gokt-realword's.
- `docs/handoff/GM-06.md` in goktmark lists the remaining perf hot spots and how to re-check after each P-ticket.

## Release assessment: 0.10.0-alpha vs 0.10.1-alpha

What `master` has since 0.9.0-alpha justifies a **minor** bump: behaviour changes visible to users (P-328 exports `protected` members in multi-package output = new Go API names; P-340 turns a Go nil into an empty value where it used to be `null`; P-329 changes what Go sees from a thrown `GoError`), a new capability (P-327 value classes over interfaces, DSLs without wrappers), and four silently-wrong fixes (P-325, P-339, P-340, plus the hidden override bug P-328 fixed).

**Recommendation: release 0.10.0-alpha after three small items, not after all tickets:**
1. P-341 (the last known silently-wrong item; one major ticket),
2. the docs site update above (users need the new nil / protected / value class rules),
3. Q796 decided (it changes how `throw skipDir!!` behaves; better in the same minor release as P-329 than in a patch).
P-330 (small, scout, no API change) can join if it is ready, else 0.10.1.

Then **0.10.1-alpha** (no breaking changes, patch-sized): P-330 if not in 0.10.0, P-331 (allocations, no API change), P-335 (stdlib additions), P-334 (things that did not compile now compile), P-333 (additive API, after its ADR-0053 amendment), P-337 (readable Go only), P-338 findings that are fixes. goktmark's final bench after 0.10.1 shows the allocation work.

**Not in 0.10.x patches:** P-332 (struct values) is an ADR-level change of how classes / `Pair` map to Go and will likely change generated signatures: release it as **0.11.0-alpha**. P-336 (naming) may rename exported Go symbols (Go consumers of exported packages break): also 0.11.0, or 0.10.x only if the chosen rules leave existing names alone.

Waiting for all tickets would hold four silently-wrong fixes back behind a research ADR (P-332); not worth it.

## Process notes learned this batch

- Make an agent's tree copy only from a **committed** master (a copy with staged but uncommitted work mixes two tickets in one diff).
- After merging tickets that change codegen, run `./gradlew launcherSync` before the gate: `gokt/` goes stale when two tickets each regenerate it from different bases (happened with P-328 + P-340).
- `git apply --3way` of agent patches conflicts only in `CHANGELOG.md` (Unreleased) and `tickets/README.md` (ticks): keep both sides.
- When two tickets touch the same lowering (`ExpressionToStatementLowering`, `IrToGo`), run the full `goldenTest` after the second merge, not only targeted goldens.
- Agent tree copies `../gokotlin-P314` .. `-P320`, `-P325` .. `-P329`, `-P339`, `-P340` are all merged and can be deleted (~1 GB each).
- No agents are running at the end of this session.

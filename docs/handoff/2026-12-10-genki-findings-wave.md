# Handoff 2026-12-10: genki findings wave (P-146 .. P-168)

Read CLAUDE.md first. The tickets are the contract; this file records state, traps and what is next. Nothing is committed: everything
below is uncommitted work on top of `0afc71d` (Version 0.4.0-alpha). Source of the findings:
`/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` (GK-019 .. GK-038, reproducers and desired Go in each entry).

## State

| Ticket | Status | Notes |
|---|---|---|
| P-146 | done | `Array.slice(IntRange)` via `IrToGo` reading a range literal at the call, `rt.SliceRange` / `SliceRangeUntil` |
| P-154 | done | defined Go func types (`tea.Cmd`) nilable in result / field / param; added `!!` at functional-option calls (see P-160) |
| P-155 | done | platform FIR checkers (`runCheckers(..., MppCheckerKind.Platform)`) on user files after fir2ir; Wasm noise filtered; ADR-0001 amended; Q503 |
| P-156 | done | `SpecializeGenericReceivers` in `InlinePhase.kt`: per-call copy of an inline member with class type args substituted |
| P-157 | done | reified `as T` / `as? T`; identity cast no-op when Go types equal |
| P-161 | done | `toMap`, `toMutableMap`, `String.dropLast` & co., `Array.joinToString` |
| P-164 | code in tree, unverified | `PackageStub.variadicElement`: `vararg cmds: Cmd?`; golden `go_nullable_vararg` needs its `.go` |
| P-165 | code in tree, unverified | `Driver.goPackageImports` rewrites `Packages cannot be imported.`; golden `go_package_import_qualifier` needs its `.err` (actual text: `go_package_import_qualifier.kt:2:18: error: Go packages are imported with .* or by member: import go.crypto.sha256.* or import go.crypto.sha256.<member>`) |
| P-167 | code in tree, unverified | `cli/.../Main.kt` `run` builds a binary and returns the child's exit code; new `CliTest` cases not run; cache key already has the toolchain fingerprint (re-verify the genki "up to date after version bump" claim) |
| P-168 | code in tree, unverified | init templates in `cli/` and `launcher/` resources; stub KDoc for multi-result calls; `launcherSync` failed earlier (cause unknown, may have been the then-broken frontend) |
| P-158 | done | defined Go map / slice types: stub `@GoName(recv = "make" / "empty") constructor()` (`PackageStub.emptyConstructor`), `GoCalls.constructor` emits `make(T)` / `T{}`; golden `go_named_map_slice`; Q504 (no `Header(map)` conversion) |
| P-159 | done | `backend/TestBoundary.kt` (run by `Driver` with `packages`): a use of a test-source declaration from another Go package is an error at each use; `CliTest` P-159 case; Q505 |
| P-163 | done | `GoNaming.resolve` ranks clashing names: type > value > function (ADR-0047); rename warning names the holder and suggests `@GoName`; golden `name_clash_type_function`, `DriverTest`; no existing golden changed |
| P-160 -> P-162, P-166 | open | stub nullability chain (same `TypeMapper` code); P-160 must also remove P-154's extra `!!` |
| DOC-04 | open, last | docs site page for gokotlin library dependencies + `reference/agents.md` refresh for the whole wave |

Routing (owner said "use major for complex tasks"): major for P-158, P-159, P-163, P-160, P-166; scout for P-162 and the P-164/165/167/168 wrap-up; scout for DOC-04 (it now verifies Gradle multi-project setups end to end). One heavy agent at a time.

The drone's final checkpoint report on P-164/165/167/168 (which of the steps below ran) is appended under "Drone checkpoint" once it arrives.

Last full `goldenTest` (no agent running): 387 passed, 1 failed (`go_package_import_qualifier`, missing `.err`).

## Next steps for P-164 / P-165 / P-167 / P-168

1. Write `tests/golden/go_package_import_qualifier/go_package_import_qualifier.err` from the real output; no stray `Unresolved reference` lines.
2. `goldenTest -Pcase=go_nullable_vararg -PupdateGolden`; the `.go` passes the slice as `X(cmds...)`.
3. `mise exec -- ./gradlew :cli:test` (new exit-code and toolchain tests included).
4. `./gradlew launcherSync`, then `launcherCheck` (step 1 fails while `gokt/init/templates/gokt.yaml.tmpl` is stale).
5. `e2eTest` (`bubbletea_showcase` with `vararg cmds: Cmd?`).
6. `./gradlew build`.
7. Completion notes, `tickets/tbd` -> `tickets/done` (files are untracked: `git add` then `git mv`, or plain `mv`), `[x]` in `tickets/README.md`.

## Owner decisions taken 2026-12-10 (already in the tickets)

- GK-025 / P-160: `(T, error)` results non-null, plus `gokt.yaml` `bind.nonNull:` list.
- GK-036 / P-166: bind Go `[]byte` as `ByteArray`.
- GK-031 / P-163: on a type/function clash the function yields.
- GK-028 / GK-029 (P-165, P-159): diagnostics only this round.

## Traps

- Several agents in one working tree break each other's Gradle runs (`ClassNotFoundException`, `NoClassDefFoundError`, jars rebuilt
  mid-test). Run one heavy agent at a time, or snapshot the tree (`rsync` to `/tmp/...`) for long suites.
- `-PupdateGolden` does not write a diagnostic case's `.err`; write it by hand.
- Never `-PupdateGolden` without `-Pcase=<name>`.
- `launcherSync` regenerates the committed `gokt/`; any change to `launcher/` sources or its resources needs it before `launcherCheck`.

## Added later on 2026-12-10

- P-169 (major, one agent together with P-170, after P-168): Gradle workspace with several gokotlin projects; `gokt init --workspace`, `gokt add app|lib` edit the `.kts` files and `go.work`. One `fun main` per project stays.
- DOC-04 now depends on P-169 and documents the workspace as the main multi-program layout.
- Later the same day: P-164, P-165, P-167, P-168 verified (build, goldenTest, e2eTest, launcherCheck, `:cli:test` green) and moved to done. Next: major on P-158 -> P-159 -> P-163, then major P-160 -> P-166, scout P-162, scout P-169, scout DOC-04.
- P-170 (major by owner request, after P-169): `gokt add app|lib|dep` in an existing single project (it stays the Gradle root; new projects next to it). DOC-04 depends on it.
- P-171 (drone): P-145 boundary gaps found by P-159.
- Commit 65ea6b7 holds everything up to P-168 (gate green: build incl. 390 goldens + launcherCheck, e2e 23/23). P-160 work is uncommitted on top.
- Owner 2026-12-10: compiler / runtime tickets go to the major from now on (P-160, P-166, P-162, P-169+P-170, P-171); DOC-04 stays scout.
- P-160 done (major): ADR-0048, `(T, error)` / `bind.nonNull` / context defaults / functional options non-null, checked at the call (`rt.NonNil`); gate green (check incl. 391 goldens + launcherCheck, e2e 23/23, plugin check). Ticket moved with plain `mv` (index untouched). Next: P-166.
- P-166 done (major): Go `[]byte` / `[N]byte` bound as `ByteArray` everywhere (ADR-0009 amendment with migration), plus nullable arrays (ADR-0019 amendment), `for (b in bytes)` and `ByteArray.reversedArray()`; gate green (check incl. goldens + launcherCheck, e2e 23/23, plugin tests). Docs site published to `documentation-static/`. Ticket moved with plain `mv`. Genki needs a small migration: `bytes()` -> `toByteArray()` and `List<Byte>` -> `ByteArray` (9 places in main, 7 in tests).
- P-162 done (major): one declaration per name: `background()` / `todo()` only in `go.context` (removed from `gokotlin.concurrent`), durations only in `gokotlin.concurrent` (removed from `gokotlin.http`); ambiguity errors list qualified candidates plus the imports that choose one (`AmbiguityMessages.kt`); `Unresolved reference 'background'. (import go.context.background)`; `StdlibExtCheckTest` guards against new duplicates. Source break for 0.4.0-alpha users (Q510): genki has 6 files with `import gokotlin.concurrent.background` (AgentTest, EngineDockerTest, EngineTest, RunHostTest, sentinel/api/Server, ServerTest), plus `dsl/Agent.kt` through the star import: 7 files -> `import go.context.background`; the error on that import names it; its `gokotlin.concurrent.seconds` imports keep working. Gate green: check (396 goldens, launcherCheck), e2e 23/23; docs site published. Ticket moved with `git mv`, index ticked.
- P-169 done (major): `gokt init --workspace`, `gokt add app|lib|dep` (JVM CLI + native launcher, identical, launcherCheck step 3), marker-block editors for `settings.gradle.kts` / `go.work` and the `gokt.yaml` dependency editor (refusal writes nothing); plugin: `goktRun` / `goktDebug` by name skip libraries and other programs, one at a time; launcher finds wrapper / pin at the build root. Q511-Q513, new P-172, P-173. Gate green (build incl. 396 goldens + launcherCheck, plugin check 26, e2e 23/23). Uncommitted.
- P-170 done (major): `gokt add` next to an existing single project (root unchanged: `gen/` and digest identical), hand-written builds (version catalog alias, root plugins, own pluginManagement), `gokt add dep . <lib>`; `--move-root` deferred to P-174 (Q514, Q515). Same gate run. Uncommitted.
- 2026-12-10 second wave: genki GK-039..GK-046 and GK-048 (found while writing genki `GOKOTLIN-0.5.0-alpha.md`) ticketed as P-175..P-183. Owner decision: fix P-175 (GK-039 blocker), P-176 (GK-043) and P-177 (GK-048) before the 0.5.0-alpha release; the rest stay open. All agents route to the major until revised. Release 0.5.0-alpha (owner), local preparation only; tags and pushes need a separate go-ahead.
- P-171 done (major): `LibraryBoundary` and `TestBoundary` share the IR walk `DeclarationUses`; the library `internal` check now sees enum entries, type arguments (`List<Hidden>`), bounds, annotations and their arguments; fake overrides skipped. Q516. Gate green (build incl. 396 goldens + launcherCheck, e2e 23/23; `export_suspend` flaked once under load, timing race in the golden). Uncommitted.
- P-177 done (major): `as? T` / `as T?` of a type parameter in a generic declaration (the Go copy `B_on[S, T any]` of an inline reified member, also unchecked `as? S`) is `rt.AsOpt[T]` / `rt.AsOptCast[T]`, the `rt.Opt[T]` of the `T?`; golden `inline_member_generic_reified_safe_cast`; Q517 (reified cast of a primitive / `String` / `null` literal operand still unsupported, P-157 follow-up), Q518. Docs site: guide/generics.mdx, decisions/casts.md (applied at merge). Q517 -> P-184.
- P-176 done (major, GK-043): `contains` / `in` / `indexOf` / new `lastIndexOf` / `remove(x)` / new `containsAll` on lists and arrays use the equality of `==`: `rt.ListContains` / `rt.ListIndexOf` / `rt.ListLastIndexOf` for data classes, interfaces (no more `S does not satisfy ~[]E`), `Any`, type parameters, nullable and `Double` elements; `slices.Contains` / `slices.Index` stay for Int / String / enum / plain final classes (`@GoIntrinsic(equalsTarget = ...)`). P-140 no longer makes a type parameter `comparable` for `contains` / `indexOf`. 5 goldens, Q519, Q520. Genki can replace its `hostHasLog` loop with `contains`.
- DOC-04 done (major, docs only): docs site pages `start/libraries` (make, use, publish a library; MVS, `path:` as replace, boundary errors, library resources per P-175) and `start/multi-program` (Gradle workspace first, growing a project with `gokt add`, projects side by side, one binary with subcommands, which to choose); `reference/agents.md` refreshed for P-146..P-177; P-175 docs-site edits applied (project-layout, embedding-files, agents, decisions/go-interop); every layout built end to end in /tmp (plain gokt, native gokt, Gradle); Q521-Q523; published to `documentation-static/`. Uncommitted, gokotlinDocs too.
- P-175 done (major, worktree `gokotlin-p175`, branch p175): a library's `@GoEmbed` resolves against the library's own `src/main/resources` (path and module), its files go below its package in the consumer's `gen/`, also in `gokt export`; the library's resources are in the build digest (`dependencies` part) and in the Gradle `dependencySources` inputs. ADR-0045 and ADR-0041 amended; e2e `library_embed`. Q524. Docs-site changes listed in the report, not applied (coordinator applies them).
- P-185 done (major): golden `export_suspend` waits for the job to start (an unbuffered channel) before `cancelAndJoin()`; 20/20 under a parallel full goldenTest. Race was in the golden (a job cancelled before it starts never runs its body).
- P-184 done (major): `IrToGo.valueOperandOperator`: `is` / `as` / `as?` of a primitive / `String` value, a box (`Int?`) or the `null` literal are decided by the static types (same type the value or `rt.Ptr`, `Any` `any(v)`, null / impossible safe cast the typed nil, tests constants); what must throw stays `rt.As` on the value as `any`; also written directly (`n is Int` of an `Int?` is `n != nil`). Golden `reified_cast_primitive_operand`; Q517 resolved. Found: `when (n) { is Int -> }` on a box or primitive subject emits `n.(type)` (vet error), pre-existing, new-ticket candidate.
- P-180 done (major): `import gokotlin.concurrent.Chan` (or `go`, `defer`, `select`, any public name of a default-imported stdlib package) says `(Chan is in package kotlin, which every file imports: no import needed)`; the names come from the stdlib sources (`LibraryNames.defaultImportPackageOf`), the hint only on import lines. Golden `concurrent_named_imports` imports all 28 public names of `gokotlin.concurrent` by name (a unit test keeps the list complete); diagnostic golden `chan_named_import`. Genki: drop `import gokotlin.concurrent.Chan`, no wildcard needed for `Chan`.
- P-182 done (major, GK-046): a Go `rune` constant beyond a Kotlin `Char` literal (`tea.KeyUp` 1114113, surrogates, negatives) is an `external val ...: Char` that reads the Go constant; `KeyPressMsg().apply { code = KeyUp }` and `when (k.code) { KeyUp -> }` work; e2e `bubbletea_showcase` covers it. Genki can drop the `1114113.toChar()` workarounds in `Headless.kt`.
- P-178 done (major, GK-040): the project search stops at the first `gokt.yaml`; without a `go.mod` there every project command (JVM CLI and native) is `gokt: app/gokt.yaml found but no go.mod in app/ ...`, exit 1, and the parent project is never built; `gokt: project <root>` when the root is not the cwd or with `--verbose`. Gate green (build incl. 402 goldens + launcherCheck).

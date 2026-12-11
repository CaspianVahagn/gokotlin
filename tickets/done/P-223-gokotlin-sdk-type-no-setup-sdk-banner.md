# P-223 · gokotlin SDK type: no "Project JDK is not defined / Setup SDK" banner on gokotlin files

| Field | Value |
|---|---|
| Stage / WP | post-POC, IntelliJ plugin (split from P-136 A3 / E3, owner decision 2026-12-11) |
| Depends on | — |
| Route | major (IntelliJ platform + K2 IDE analysis; the risk is silent JDK mapping, not the code size) |
| Spec | docs/open-questions.md Q189 (and Q177 for the sibling banner), [ADR-0014](../../docs/adr/0014-ide-modules-without-jdk.md), ADR-0010, ADR-0012, [docs/ide.md](../../docs/ide.md) § "The IDE-analysis modules have no JDK" and § "Module SDK (P-97)", `intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktModuleSdk.kt` |

## Goal
Every gokotlin file (repository `ide-*` / `stdlib` modules and user projects from `gokt init` / the Gradle plugin) opens with no "Project JDK is not defined / Setup SDK" banner, and K2 still maps no `java.*` class onto `kotlin.String` / collections.

## Owner decision (2026-12-11)
P-136 E3 is decided as option (b): build it. The banner still shows (A3 checked by the owner) and makes correct sources look broken. "Ignore it" is no longer the answer.

## Cause (verified 2026-12-11 against IntelliJ IDEA 2026.2.3, build 262.10968.63, bundled Kotlin plugin)
The banner comes from `org.jetbrains.kotlin.idea.configuration.KotlinSetupEnvironmentNotificationProvider` (`plugins/Kotlin/lib/kotlin-plugin.jar`, a project-level `com.intellij.editorNotificationProvider`). `collectNotificationData` checks, in this order:
1. advanced setting `kotlin.enable.autoconfiguration` ("Enable Kotlin autoconfiguration", default `true`): when it is `false`, no banner at all;
2. a Kotlin file, a `KtFile` of `KotlinLanguage`, not an incomplete model, in a module, in source content / a Kotlin source root;
3. **`ModuleRootManager.getInstance(module).sdk == null && file.platform.isJvm()`**: then it shows the "Setup SDK" panel (`createSetupSdkPanel`);
4. otherwise the "Kotlin not configured" panel (Q177), when the module group needs it.

`GoktModuleSdk.clear` (S8-13, P-97) sets `sdk = null` on exactly these modules on purpose (ADR-0014), so condition 3 is always true there. The banner does not check whether the SDK is a Java SDK. A non-null SDK with no class roots is enough to make it go away.

## Approach
Replace "no SDK" with an **empty gokotlin SDK**:
- `GoktSdkType : SdkType("gokotlin")` (not a `JavaSdkType`), registered as `<sdkType>` in `plugin.xml`: no home path needed (`suggestHomePath` null, `isValidSdkHome` true for the marker dir or always), no roots, `isRootTypeApplicable` false for `OrderRootType.CLASSES` and so the UI cannot add JDK jars, icon + presentable name "gokotlin (no JDK)", version string = plugin version.
- `GoktModuleSdk` gets or creates one application-level SDK of that type (`ProjectJdkTable`, name `gokotlin`, created in the same write action as the commit, reused across projects, never duplicated) and sets it on the analysis / project modules instead of `null`. `needsClearing` becomes "SDK is not the gokotlin SDK" (inherited or a JDK). The single `multiCommit` per run (S8-04 freeze fix) stays.
- Same hooks as today: `GoktSdkImportListener` (after every Gradle import) and `GoktSdkStartupActivity`. A module that still has `null` from an older plugin version is migrated to the gokotlin SDK.
- The project SDK is not touched: JVM modules of the repository (`compiler/*`, `cli`, ...) keep their JDK.

Fallback, only if the spike (step 1 below) shows that K2 or the Gradle/Kotlin import misbehave with a non-Java module SDK: wrap the provider. Unregister `KotlinSetupEnvironmentNotificationProvider` from the `editorNotificationProvider` EP at plugin start and register a delegate that returns `null` for gokotlin modules (`GoktModuleSdk.analysisModules`) and delegates otherwise. That uses `ExtensionPoint.unregisterExtension(Class)` and couples us to a Kotlin-plugin class name, so it needs an ADR-0001-style entry in the plugin README. Do not use the global advanced setting as the fix (see Scope).

## Scope
- in: `GoktSdkType`, the gokotlin SDK in place of `<No SDK>`, migration of `null` modules, tests, docs (ide.md, plugin README, ADR-0014 amendment), Q189 resolved.
- in (check only): whether the same change also removes the "Configure Kotlin in project" banner (Q177 c). Record the result in Q177, but do not fix it here if it stays.
- out: the "Configure Kotlin" banner if it stays (new ticket if wanted, Q177); `-no-jdk` handling of the IDE (ADR-0010); setting `kotlin.enable.autoconfiguration` programmatically (it is IDE-wide and would hide Kotlin's setup help in every other project); users without the plugin (they keep the manual `<No SDK>` and the banner, documented).

## Deliverables
- `intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktSdkType.kt` (new): the SDK type + `GoktSdk.getOrCreate()`
- `intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktModuleSdk.kt`: set the gokotlin SDK instead of `null`; rename `clear` to something like `apply`, but keep the call sites working
- `intellij-plugin/src/main/resources/META-INF/plugin.xml`: `<sdkType implementation="gokotlin.intellij.GoktSdkType"/>`
- `intellij-plugin/src/test/kotlin/gokotlin/intellij/GoktModuleSdkTest.kt`: updated expectations + new cases
- `docs/adr/0014-ide-modules-without-jdk.md`: amendment "Decision (P-223, date): empty gokotlin SDK instead of none"
- `docs/ide.md` (lines about "Setup SDK" / `<No SDK>`), `intellij-plugin/README.md` (the "Project JDK is not defined" known-limit bullet), the docs site pages that repeat them (`../gokotlinDocs/src/content/docs/` IDE / start pages), `docs/open-questions.md` Q189 (then moved to `docs/close_questions.md`), P-136 A3/E3 ticked with a pointer here

## Steps
1. **Spike first (stop and report if it fails):** in `runIde` against 2026.2.3, give `stdlib.main` and an `ide-*` module a hand-made empty SDK of a custom type. Check: (a) banner gone; (b) `stdlib/src/kotlin/String.kt`, `Lazy.kt`, `Aggregates.kt` show no red, `"".isEmpty()` and `1 !in listOf(2)` resolve (no `java.lang` mapping, the S8-13 errors); (c) after a Gradle sync the import does not choke on a non-Java SDK (Kotlin facet import, `ProjectDataImportListener` ordering); (d) Project Structure opens without an error for that module.
2. Implement the approach above.
3. Tests (heavy fixture, like the existing `GoktModuleSdkTest`): modules with a JDK / inherited SDK / `null` get the gokotlin SDK; plain JVM modules keep their JDK; one SDK in `ProjectJdkTable` after two runs and two projects (no duplicates); idempotent (second run changes nothing, no commit); the SDK has no `CLASSES` roots. If the fixture can load the Kotlin plugin's provider: `KotlinSetupEnvironmentNotificationProvider().collectNotificationData(project, file)` returns `null` for a `.kt` file in such a module. Otherwise add that as a manual step.
4. Manual check (owner, write it as numbered steps in `docs/ide.md`): fresh clone + sync, open `stdlib/src/kotlin/String.kt`, `tests/e2e/io_writer/.../Main.kt`, a `gokt init` project's `Main.kt`: no "Setup SDK" banner, no red, the known type error still shows; Project Structure > Modules shows SDK `gokotlin`.

## Acceptance criteria
- [ ] no "Project JDK is not defined / Setup SDK" banner on gokotlin files in this repository and in a `gokt init` project, after sync and after reopening the IDE (owner-verified, recorded in Q189) — **pending user verification** (docs/ide.md, "Manual check of the gokotlin SDK"); headless: `testNoSetupSdkBannerWithTheGoktSdk`
- [x] the S8-13 false errors stay gone (`String.kt`, `Aggregates.kt`, `isEmpty`, `!in`): no JDK classes reach gokotlin modules — headless: no roots (`testGoktSdkIsEmpty`), K2 `findClass` finds no `java.lang` / `java.util` class (`testK2FindsNoJdkClassWithTheGoktSdk`, control with the JDK); the files themselves under `-Xstdlib-compilation`: owner step 2
- [x] JVM modules of the repository keep their JDK; exactly one `gokotlin` SDK in the SDK table
- [x] `mise exec -- ./gradlew -p intellij-plugin test` green with the new cases (sentinel gate 2026-12-11: 95 tests, 0 failures) — `GoktModuleSdkTest` green (15 tests); the full plugin suite is the sentinel gate run
- [x] Q177 (c) result recorded (banner gone or still there)
- [x] ADR-0014 amended, docs/ide.md + plugin README + docs site updated and published (`pnpm run publish`)
- [x] Definition of Done (CLAUDE.md) satisfied (no compiler output change: goldens untouched)

## Notes
- Interim workaround for the owner, no code: Settings | Advanced Settings | Kotlin | uncheck "Enable Kotlin autoconfiguration" (`kotlin.enable.autoconfiguration`). Step 1 of the provider then returns `null`, so both banners go away, but for every project in that IDE. Mention it in `docs/ide.md` as the option for users without the plugin.
- `SdkType` subclasses must have a no-arg constructor for the EP. Keep `saveAdditionalData` / `loadAdditionalData` empty. `SdkConfigurationUtil` / `ProjectJdkTable.addJdk` need a write action.
- The K2 IDE builds an SDK module from the module SDK's `CLASSES` roots. Empty roots should mean nothing is mapped, but that is exactly what step 1 (b) has to prove; the existing test cannot (no `-Xstdlib-compilation` in the fixture, see its KDoc).
- Freeze guard (S8-04): about 500 golden / debug modules. One write action, one `multiCommit`. Do not set the SDK per module with `ModuleRootModificationUtil`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11 (owner GUI check **pending user verification**)
- Summary: `intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktSdkType.kt` (new): `GoktSdkType : SdkType("gokotlin")`, presentable "gokotlin (no JDK)", not a `JavaSdkType`, no home (`suggestHomePath` null, `isValidSdkHome` true, `sdkHasValidPath` true so Project Structure does not show it red), `isRootTypeApplicable` false (no roots of any type), `allowCreationByUser` false, no additional data, version = plugin version; `GoktSdk.getOrCreate(project)` finds the SDK by type in `ProjectJdkTable.getInstance(project)` (name `gokotlin` preferred, a renamed one reused), else creates and adds it (a unique name if a JDK is already called `gokotlin`), refreshing a stale version string. `GoktModuleSdk.clear` became `apply`: modules whose SDK is not of that type (JDK, inherited, `null` from older plugin versions) get the SDK; the SDK is fetched/created inside the same single write action and the single `multiCommit` (S8-04). Call sites `GoktSdkImportListener` / `GoktSdkStartupActivity` call `apply`. `plugin.xml`: `<sdkType implementation="gokotlin.intellij.GoktSdkType"/>`.
- Spike (step 1), headless instead of `runIde` (no GUI available to the agent): (a) `KotlinSetupEnvironmentNotificationProvider().collectNotificationData` on a `.kt` file in a source root of an `ide-*` module (JPS fixture with a `kotlin-stdlib` library, needed by `kotlinStdlibExistsOnDiskForJPS`) returns the "Project JDK is not defined" panel with SDK `null`, nothing with the gokotlin SDK, and the panel again after resetting to `null` (so the provider really reaches the SDK check); no platform `ProjectSdkSetupValidator` reports an error. (b) K2 Analysis API `findClass` finds `java.lang.String` from a JDK module (control) but no `java.lang.String` / `CharSequence` / `java.util.Collection` / `List` from the gokotlin module, while `kotlin.String` resolves. (c) Gradle sync and (d) Project Structure: owner steps in `docs/ide.md`. Nothing broke, so no fallback (provider wrapper).
- Deviations from ticket/spec (+ ADR link): `clear` renamed to `apply` without a deprecated alias (only the two call sites and the test used it). The spike ran headlessly (above), not in `runIde`. Amendment in [ADR-0014](../../docs/adr/0014-ide-modules-without-jdk.md) "Decision (P-223, 2026-12-11)".
- Findings / open questions: Q189 disposition `resolved (P-223, 2026-12-11), owner GUI check pending` (stays in open-questions.md until the owner steps pass); Q177 (c): headless, no banner at all in the JPS fixture; Gradle module is owner step 7.
- Verification: `mise exec -- ./gradlew -p intellij-plugin test --tests 'gokotlin.intellij.GoktModuleSdkTest'` -> BUILD SUCCESSFUL, 15 tests, 0 failures; `mise exec -- ./gradlew -p intellij-plugin buildPlugin` -> BUILD SUCCESSFUL (zip contains `GoktSdkType` and the `<sdkType>`); `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)` -> 66 pages built into `documentation-static/`. Full plugin test suite: sentinel gate. Goldens untouched (no compiler change).

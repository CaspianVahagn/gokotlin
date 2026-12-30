# ADR-0014: IDE analysis modules have no module SDK (set by the gokt plugin)

Status: Accepted (GUI check pending user verification), amended by P-223 (2026-12-11, below: an empty gokt SDK instead of none). Ticket S8-13, finding Q187. Amends ADR-0010.

## Problem

ADR-0010 gives the `:ide-*` / `:stdlib` modules the arguments `-Xstdlib-compilation -no-stdlib -no-jdk`. IntelliJ ignores `-no-jdk` and analyses a module against its module SDK (the toolchain JDK from the Gradle import). K2 then maps `kotlin.String` / `CharSequence` / `Iterable` / `Collection` to `java.lang` / `java.util` and adds their members: `stdlib/src/kotlin/String.kt` reports a missing `subSequence`, `"".isEmpty()` is unresolved, `iterator()` is ambiguous. `gokt` and the `-PideProbe` compile are unaffected, so the probe check of ADR-0010 cannot see this class of error (reproduced by removing `-no-jdk` from the arguments).

## Options

1. **Gradle import gives the modules no SDK.** The module SDK comes from the Gradle IDEA model (`javaLanguageSettings.jdk`: the toolchain, else the Gradle JVM); the `idea` plugin DSL has no "no SDK" value, and a Kotlin target without a JDK means Kotlin Multiplatform (common / metadata compilation), a rewrite of the 157 modules, `-PideProbe`, `ideStubs` and the per-case modules. Not attempted: no small, verifiable change exists.
2. **The gokt plugin clears the SDK (chosen).** `GoktModuleSdk` sets the module SDK of the analysis modules (`<root>.ide-*[.main|.test]`, and `<root>.stdlib.*` in a project that has `ide-*` modules) to none: after every Gradle import (`ProjectDataImportListener.onImportFinished` / `onFinalTasksFinished`, subscribed on the project message bus through `<projectListeners>`) and at project startup (`ProjectActivity`, for the state persisted by the last import). It is idempotent and leaves all other modules alone.
3. **Manual `<No SDK>` in Project Structure.** The next Gradle sync resets it; only a fallback for users without the plugin.

## Consequences

- The fix needs the plugin (ADR-0012); without it the stdlib files show the false errors. `docs/ide.md` states this and the manual fallback (lost on every sync).
- Tested: `GoktModuleSdkTest` (heavy fixture: modules with an SDK or inherited SDK lose it, plain modules and a `stdlib` module without `ide-*` siblings keep theirs, idempotent). Not tested headlessly: that K2 then really maps no JDK classes (the fixture cannot set `-Xstdlib-compilation` through public API), and that the import listener fires in a real Gradle sync. Both are the manual steps in `docs/ide.md` (pending user verification, S8-13).
- A module with no SDK is the expected, supported IntelliJ state; the IDE shows "Module SDK is not defined" in Project Structure only.

## Decision (P-223, 2026-12-11): empty gokt SDK instead of none

**Why.** A module with no SDK makes the Kotlin plugin show "Project JDK is not defined / Setup SDK" on every file of it (Q189): `KotlinSetupEnvironmentNotificationProvider` (bundled Kotlin plugin, IntelliJ IDEA 2026.2.3) shows that panel when `ModuleRootManager.sdk == null` and the file's platform is JVM. It does not check whether the SDK is a Java SDK. The banner makes correct sources look broken, and clicking "Setup SDK" would put the JDK back (owner decision 2026-12-11, P-136 E3 option b).

**Decision.** Option 2 stays, with a different target: `GoktModuleSdk` sets the analysis modules (and a gokt project's modules, P-97) to the **`gokotlin` SDK** instead of none. `GoktSdkType` (`SdkType("gokotlin")`, registered as `<sdkType>`, presentable name "gokt (no JDK)") is not a `JavaSdkType`, has no home (`suggestHomePath` null, every home valid, `sdkHasValidPath` true so Project Structure does not show it red), no roots (`isRootTypeApplicable` false, so the SDK editor cannot add JDK jars), no additional data, and cannot be created by hand (`allowCreationByUser` false). `GoktSdk.getOrCreate` looks the SDK up by type in the SDK table of the project's environment (`ProjectJdkTable.getInstance(project)`), preferring the name `gokotlin`, and adds it only when there is none, inside the one write action of the one `multiCommit` (S8-04 freeze fix kept). A module is changed when its SDK is not of that type: a JDK, an inherited project SDK, or none (modules migrated from earlier plugin versions). The prior art is the Kotlin plugin's own `KotlinSdkType`, the empty SDK it gives non-JVM modules.

**The guarantee is kept.** K2 builds a module's SDK library from the SDK's `CLASSES` roots; the gokt SDK has none, so nothing is mapped onto `kotlin.String` / collections, as with no SDK. Fallback considered and not needed: replacing the Kotlin plugin's provider by a delegate that returns null for gokt modules (`ExtensionPoint.unregisterExtension` plus a dependency on a Kotlin-plugin class name). Rejected as the fix: setting the IDE-wide advanced setting `kotlin.enable.autoconfiguration` (it hides Kotlin's setup help in every other project; documented only as the workaround without the plugin).

**Consequences.**
- Tested headlessly (`GoktModuleSdkTest`): modules with a JDK, an inherited SDK or none get the gokt SDK; JVM modules and the project SDK keep their JDK; exactly one gokt SDK after several runs and a second open project; a JDK the user named `gokotlin` is left alone; idempotent (second run changes nothing); the SDK has no roots of any type and no home; `KotlinSetupEnvironmentNotificationProvider.collectNotificationData` returns the "Setup SDK" panel for a `.kt` file of such a module with SDK none and no banner with the gokt SDK, and no platform `ProjectSdkSetupValidator` reports an error; K2 (Analysis API `findClass`) finds no `java.lang.String`, `CharSequence`, `java.util.Collection`, `List` from that module while it finds `java.lang.String` with the JDK. Still owner checks (`docs/ide.md`, "Manual check of the gokt SDK"): a real Gradle sync, Project Structure, the S8-13 errors under `-Xstdlib-compilation`, the "Configure Kotlin" banner on a Gradle module (Q177 c).
- One more application-wide (per environment) SDK entry, `gokotlin`, in the user's SDK table. Removing it is harmless (recreated at the next sync / project open).
- Disabling or uninstalling the plugin leaves modules that name an SDK of an unknown type: the user sets them to `<No SDK>` (documented). Users without the plugin keep the manual `<No SDK>` and the banner.

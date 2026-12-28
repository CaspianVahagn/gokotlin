# 0067 · IDE analysis model without Gradle: modules of the plugin in the workspace model

## Status

Accepted (2026-12-26 by the owner, after the spike of P-465). Amends ADR-0010 (the model comes from Gradle only).

## Context

A gokotlin project such as a genki pipeline in `.genki/` is `gokt.yaml`, `go.mod`, `go.sum` and `src/`. ADR-0010 gets the IDE model from a Gradle import, so these files are plain text in the IDE. P-465 wants highlighting and navigation with nothing written into the project. The spike asked: does a module that the plugin makes itself carry the model, can it lie inside another module, and what do two such projects need?

## Decision

One module per gokotlin directory, added by the plugin through the workspace model with an entity source that is not saved (amendment below):

- content roots (each also a source root): the real source directories of the project, the source directories of its `dependencies:`, the stubs and **its own copy of the stdlib** in a work directory outside the project;
- the gokotlin SDK (P-223);
- a Kotlin facet with the compiler arguments of ADR-0010.

No Gradle build, no `.iml`, nothing in `.idea/`. The fallback of the ticket (a Gradle build in the work directory, linked as a second project) is not needed and was not built.

The module code is `GoktWorkspaceModule.kt` of the plugin (P-683); `GoktWorkspaceModuleTest` keeps the results below as regression tests.

## Results of the spike

Headless tests on IntelliJ IDEA 263.8311.190 (K2), with a copy of `.genki/` of this repository, the stubs of `gokt bind` 0.20.0-alpha (162 files), genki-gokt v0.2.0 from the Go module cache (90 files) and `stdlib/src` (96 files).

### 1. Compiler arguments from the facet: works

With all arguments of ADR-0010: the three pipeline files have 0 errors; a probe file has exactly its three (a type mismatch, `java.lang.String`, an unknown function); `println`, `defer`, `graphemes`, `String` and `Int` resolve into the stdlib sources, `getgid` into the stubs, `pipeline` and `stage` into the library. Errors over all files: pipeline 0, library 0, stdlib 0, stubs 328, all `UNRESOLVED_REFERENCE` in stubs of indirect packages (the Gradle probe of the ticket's evidence reported 329 with gokt 0.17.0).

| Left out | Effect in the editor |
|---|---|
| the whole facet | 105 errors in the user files, 5948 in the stdlib |
| `-Xallow-kotlin-package` | 104 and 5948 (`KOTLIN_PACKAGE_USAGE`, `java.io.Serializable` as a supertype of `String`, ...) |
| `-XXLanguage:+FullValueClasses` | `VALUE_CLASS_WITHOUT_JVM_INLINE_ANNOTATION` on a `value class` |
| `-Xstdlib-compilation` | none seen on these sources; kept for parity with the compiler |
| `-XXLanguage:-IntrinsicConstEvaluation` (added with Kotlin 2.5, P-514) | none seen in IntelliJ 2026.2 (`const val BIG = 4294967295u + 1u` is an error with and without it; the metadata compiler of `-PideProbe` accepts it without); kept for parity with the compiler |

`-no-jdk` is ignored by the IDE as before (ADR-0014): the gokotlin SDK keeps the JDK out. A headless run shows no editor banner on the file.

### 2. Inside the content of another module: works

The deeper content root wins: the plugin's module owns the files, and they are not in the outer module's scope. Checked with an outer module that has the project directory as content root, as source root, and with `.genki/` excluded (**the exclusion does not stop it**, so detection has to skip excluded directories itself).

A **real Gradle sync runs headless** (Gradle 9.5.0, offline, an outer `java` build around `.genki/`): the plugin's module, its roots, SDK and facet survived the first sync, a re-import, and a re-import after a new subproject, whether it was added before or after the first sync. One sync failed inside Gradle's model transfer (`Key 39 is missing in the map`) when the test renamed the root project between two syncs; it was not repeated without the module, so its cause is not known (the message and stack name nothing of the plugin).

After the project is saved, no `.iml` and no file of `.idea/` names the module or the work directory, and `.genki/` is byte-identical. After close and reopen **the module is gone** (the tests run without the IDE's workspace model cache), so the plugin must add it at every project open.

### 3. Two projects in one window: a stdlib copy per module

| Layout | Errors | Setup | Heap after analysing all files |
|---|---|---|---|
| stdlib and library as roots of both modules | as for one project | 1.6 s | +48 MB |
| **a stdlib copy per module**, library root shared | as for one project | 1.7 s | +53 MB |
| one stdlib module, the others depend on it | **24 more `INVISIBLE_REFERENCE` in the stubs of each project** (`LowPriorityInOverloadResolution` is `internal`) | 4.6 s | +89 MB |

(Measured in a warm test JVM, on a loaded machine: compare the rows, not the absolute values.)

The shared module does not work. A shared root analyses correctly, but the file belongs to the first module only (go to definition from project B into the stdlib continues in A's context, and IntelliJ's own Gradle import forbids the layout, P-189). A copy per project costs about 1 MB of disk and nothing measurable, so it is proposed. The library sources stay one directory in the Go module cache, shared when two projects use the same version: it works, with the same ownership rule.

## Cost

- **Time and memory, first setup of `.genki/`:** `gokt bind` 12 to 18 s with a warm Go module cache, peak 1.2 GB in a child process; an unchanged run 1.4 s and 40 MB (load average 13 during these runs; one unchanged run took 8 s). Module and indexes 4.9 s, first highlighted file 7.4 s (first run of a test JVM), later files 0.1 to 2.7 s; about 60 MB more heap after highlighting the four files.
- **Disk:** stubs 6 MB, binding cache 21 MB, stdlib 1 MB per project.
- **Code (estimate):** module and facet 90 lines (written), detection, trust and prompt 150, work directory, `gokt bind` and refresh 250, removal and clean-up 80, tests 400; `gokt bind --out` in the launcher 60.

## Risks

- The facet is set through Kotlin plugin classes (`getOrCreateFacet`, `configureFacet`, `KotlinFacetSettings`) that are not a public API. Only build 263 was run here; the plugin also declares 262. The regression tests show a change.
- **The plugin as it is today would start Gradle for such a directory** (P-653): a change of `.genki/go.mod` or of its imports calls `goktSync` in `.genki/`.
- The Run / Debug gutter icons appear in `.genki/` today (`go.mod` next to `src/main/kotlin`); P-465 wants them off unless running is wanted.
- The library, stubs and stdlib roots are module content: they show in the Project view, are searched and inspected, and a refactoring could try to edit them (the module cache is read-only on disk).
- An inspection of the whole project analyses the stubs: 15 to 30 s for 162 files, and 328 errors that are not in the user's code.
- Test and fixture directories were not tried (one module for all of them is assumed).

## Only checkable in the IDE

The Project view with the four roots; Kotlin autoconfiguration and banners in a real window; a Gradle sync in the IDE with auto-reload; `git status` of the repository after all of it.

## Owner decisions (2026-12-26)

1. The work directory is in the IDE's system directory (removed with the IDE).
2. Each project has its own copy of the stdlib.
3. The errors in the stubs of indirect packages stay for now, as in a Gradle project (Q1400).
4. Run / Debug is off in a project without run support, such as `.genki/`.

## Amendment (2026-12-27, P-683): the entity source is the platform's

The spike had an entity source class of its own. The IDE keeps the model of the whole project in a cache, and writing it fails for an entity source without generated metadata (`MissingMetadataStorage`; the generator belongs to the IntelliJ build). With the plugin's module in it the cache of the project would not have been saved. The modules therefore use `NonPersistentEntitySource` of the platform, and the plugin knows its own by a content root below its work directories. The platform leaves modules with this source out of the cache (`RemoveTransientJpsEntities`), so a restart never restores them: the plugin adds them at every project open, and nothing is left behind when it is uninstalled. This answers the question of the restart below "Only checkable in the IDE". `testTheModuleDoesNotKeepTheIdeFromCachingTheProject` writes and reads such a cache.

## Amendment (2026-12-27, P-685): what "Run / Debug is off" covers

No Run / Debug icon on `fun main` in a gokotlin directory that no Gradle import covers **and that lies inside the project**, whether it is set up or not. The directory that was opened as the project keeps the icons: it is the program the user works on (the S8-09 case, `gokt run` without Gradle). The run configuration of the context menu stays in both: it is asked for by name, breakpoints stay, and without it the Kotlin plugin offers a JVM run of the analysis-only module that cannot work (its producers can only be switched off for a whole project, in a file of `.idea/`).

## Alternatives rejected

- **A Gradle build in the work directory** (the fallback): works on paper (the ticket's evidence probed it with the CLI), costs a Gradle daemon, and the plugin's module is simpler than linking and syncing a second project.
- **One shared stdlib module:** see question 3.

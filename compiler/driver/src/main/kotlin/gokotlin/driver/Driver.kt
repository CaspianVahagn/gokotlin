package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.IrToGo
import gokotlin.backend.LibraryDemand
import gokotlin.backend.LibraryMode
import gokotlin.backend.codegen.GoPackage
import gokotlin.backend.codegen.PackageMap
import gokotlin.backend.Phases
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import gokotlin.frontend.Severity
import gokotlin.goast.Gofmt
import gokotlin.goast.GofmtException
import gokotlin.goast.LineDirectivePolicy
import gokotlin.goast.Printer
import java.nio.file.Path

/** Outcome of [Driver.compile]. [exitCode]: 0 ok, 1 diagnostics (frontend or gokotlin), 2 internal error. */
class CompileResult(
    val exitCode: Int,
    /** Rendered diagnostics of user files in report order (`file.kt:3:5: error: ...`); also warnings. */
    val diagnostics: List<String>,
    /** Written `.go` files, in generation order. */
    val files: List<Path>,
    /** Set for exit code 2. */
    val internalError: String? = null,
    /**
     * Every file this compile produced, [files] and the files next to them (`.gokt-marks`, the `@GoEmbed` copies), whether or not their bytes changed (P-188): the caller removes the
     * rest of a previous output tree ([OutputFiles.prune]) instead of deleting it before the compile.
     */
    val outputs: List<Path> = files,
    /** P-198b: the header files written for [HeaderRequest], in the order of its sources; empty without a request. */
    val headerFiles: List<Path> = emptyList(),
    /**
     * P-198c (ADR-0045 B', rule 2): what the program needs from each library it was compiled against by header ([Driver.compile]'s `libraryHeaders`), by library name,
     * sorted; empty without headers. Set also when the compile fails because a header lacks a demanded helper's name (the library's compile must generate it).
     */
    val demands: java.util.SortedMap<String, gokotlin.backend.LibraryDemand> = java.util.TreeMap(),
    /** P-198e: the `internal` / `protected` exports of the compiled packages (the lines of [Driver.MARKS_FILE]), sorted; a library's go into the program's file. */
    val apiMarks: List<gokotlin.backend.codegen.GoNaming.ApiMark> = emptyList(),
    /** P-198f: one pass of a library with `@file:GoBuild` files: the demand keys it could not serve (`<kind> <key>` -> message, [gokotlin.backend.LibraryMode.unserved]). */
    internal val unservedDemand: Map<String, String> = emptyMap(),
    /** P-401 (ADR-0057): the call sites the closed world of a `--prod` compile made direct or left, over every selection; null for a compile without a closed world. */
    val closedWorld: gokotlin.backend.ClosedWorld.Stats? = null,
) {
    val ok: Boolean get() = exitCode == 0

    /** P-401: the direct calls of the closed world, null without one (for a caller that does not see the backend). */
    val closedWorldDirect: Int? get() = closedWorld?.direct

    /** P-401: [closedWorld] as one line, `N direct calls; skipped: ...`; null without a closed world. */
    val closedWorldSummary: String? get() = closedWorld?.summary()
}

/**
 * P-198b (ADR-0045, amendment "Amended for P-198"): write the header of the library sources [sources] (a subset of the compiled ones) into [outDir], each at its path relative to
 * [base] (`<outDir>/genki/dsl/Agent.kt` for `<base>/genki/dsl/Agent.kt`). The header is an extra output: the Go of the compile is the same with or without it.
 */
class HeaderRequest(val sources: List<Path>, val base: Path, val outDir: Path)

/** Where one Kotlin package is generated (S8-02): the Go [importPath] others use, the package clause [name] and the output directory [dir]. */
class PackageTarget(val importPath: String, val name: String, val dir: Path)

/** How `//line` directives spell the `.kt` path (Q3, docs/debugging.md); [NONE] writes none (`gokt export --no-line`, P-44, ADR-0030 #11). */
enum class LinePaths { RELATIVE, ABSOLUTE, NONE }

/** The compile sequence of spec 01-pipeline.md: analyze, lower, generate, print, gofmt, write. Deterministic. */
object Driver {
    /**
     * Compiles [sources] into `<outDir>/<kt basename>.go`, all in Go package `main` (package mapping is S1-10 / S8-01).
     * Paths in diagnostics and (with [LinePaths.RELATIVE]) in `//line` directives are rendered relative to [root] when
     * the source lies below it, with forward slashes; [LinePaths.ABSOLUTE] writes absolute paths (machine specific). [stubs] are the Go binding stubs (S5-04, written
     * by the native `gokt`'s stub generator since P-260): analysed with the program, no Go is generated for them. [packageName] is the Go package of every written file (`gokt build`, S8-01).
     * With [packages] (S8-02) every Kotlin package is a Go package of its own: [packages] tells where, files are written into `PackageTarget.dir` (created), [outDir] is unused,
     * and a dependency cycle between packages, or a use of the `main` package by another, is a diagnostic (Go has no import cycles and cannot import `main`).
     * [env] is the environment of `gofmt` (null: the one of this process; a warm compiler passes the one of the request, P-49).
     * [testSources] (P-45) are the Kotlin tests: they, and every file with a `@Test` function, are written as `<name>_test.go` (`GoFile.test`), which `go test` compiles with the
     * package and `go build` leaves out; two sources that would produce the same file name are an error. With [packages], a use of a test declaration from another Go package is an error
     * (P-159, [gokotlin.backend.TestBoundary]): `go test` would not find it.
     * [fixtureSources] (P-296, ADR-0052): the files of `src/testFixtures/kotlin`, compiled by a test build only: ordinary `.go` files of their package (not `_test.go`) that the tests of every package can use;
     * a use from a main source is an error ([gokotlin.backend.TestBoundary]).
     * [exportCheck] (P-37, ADR-0030 #3): the program is a library whose exported Go names are a promise; an exported overload or an exported name that the compiler had to number
     * (`Show_Int`, `Counter_2`) is an error with `@GoName` as the fix. Off for a normal build (the mangling stays, no error).
     * [marksDir] (P-43): where [MARKS_FILE] is written when the packages have `internal` or `protected` exports (`gen/` of the project; default [outDir]).
     * [libraryFiles] (P-145, ADR-0045): the sources of the gokotlin libraries the project depends on, each with the name of its library. They are compiled like the project's own files; a use of an `internal`
     * declaration of one of them in a file of the project is an error ([gokotlin.backend.LibraryBoundary]).
     * [resources] (P-117, ADR-0041): the directory the patterns of `@GoEmbed` are resolved against; the matched files are copied below the directory of the Go package of the declaration. Null: no resources (a pattern matches nothing).
     * [libraryResources] (P-175): the resources directory of each library of [libraryFiles], by library name: a `@GoEmbed` in a file of a library is resolved against the resources of the project that
     * declares it, not against [resources]; its files are copied below the library package's directory like the project's own.
     * [lineBase] (P-298, ADR-0011): with [LinePaths.RELATIVE] a `//line` path is relative to the directory of the Go file that holds it (Go resolves it against that directory), e.g. `../../../src/main/kotlin/Main.kt`
     * for `gen/cmd/app/Main.go`. A source outside [root] keeps its absolute path. [lineBase] (the golden runner) says where the Go files are *taken to lie*: the directory of a file is then [lineBase] plus its
     * directory relative to [outDir], so that the text does not depend on the machine's work directory. Null: the real directory.
     * [header] (P-198b): also write the library header of some of the [sources] ([HeaderRequest]); the Go output does not change. With `@file:GoBuild` files (P-198f) the header of a
     * source is written by the pass that writes its Go (so its Go names are that pass's), and the header of a constrained source keeps its `@file:GoBuild`.
     * [libraryHeaders] (P-198c, ADR-0045 B'): the headers of the libraries (written by a [HeaderRequest]) that [sources] are compiled against instead of the libraries' sources, each with the
     * name of its library: analysed with the program, no Go is written for them, every Go name of a library declaration is the one its header records, a use of an `internal` one is an error
     * as for [libraryFiles], and [CompileResult.demands] says which helpers the program needs from each library. Needs [packages] (a library is another Go package, ADR-0045 #6).
     * P-198f: a header file with `@file:GoBuild` takes part in the selections of the program's own constrained files, as the library's source did under A: every pass sees
     * the program files and the header files of one selection.
     * [libraryMarks] (P-198e): the `internal` / `protected` exports of those libraries ([CompileResult.apiMarks] of their compiles), written into [MARKS_FILE] with the program's.
     */
    fun compile(sources: List<Path>, outDir: Path, root: Path? = null, linePaths: LinePaths = LinePaths.RELATIVE, stubs: List<Path> = emptyList(), packageName: String = "main", packages: ((String) -> PackageTarget)? = null, env: Map<String, String>? = null, testSources: Set<Path> = emptySet(), exportCheck: Boolean = false, marksDir: Path? = null, resources: Path? = null, libraryFiles: Map<Path, String> = emptyMap(), libraryResources: Map<String, Path> = emptyMap(), lineBase: Path? = null, fixtureSources: Set<Path> = emptySet(), header: HeaderRequest? = null, libraryHeaders: Map<Path, String> = emptyMap(), libraryMarks: List<gokotlin.backend.codegen.GoNaming.ApiMark> = emptyList(), closedWorld: Boolean = false): CompileResult =
        compileSelections(sources, outDir, root, linePaths, stubs, packageName, packages, env, testSources, exportCheck, marksDir, resources, libraryFiles, libraryResources, lineBase, fixtureSources, header, null, libraryHeaders, libraryMarks, closedWorld = closedWorld)

    /**
     * P-198d (ADR-0045 B', amendment "Amended in P-198d"): the import path prefix of a library compiled alone. Package `a.b` of the library is `$LIBRARY_IMPORT_PREFIX/a/b`; the copy
     * into a program's `gen/` (P-198e) rewrites the prefix to `<program module>/gen`, where A generates the package. A valid Go import path (`.invalid` is a reserved top-level domain, RFC 2606),
     * so the files are gofmt-clean as written, and a Go module of this path vets them.
     */
    const val LIBRARY_IMPORT_PREFIX = "gokt-library.invalid"

    /**
     * P-198d: the start of a relative `//line` path of a library compiled alone: `//line @gokt-library/src/main/kotlin/lib/Lib.kt:3` for `<root>/src/main/kotlin/lib/Lib.kt`. The copy (P-198e) rewrites it to
     * the path from the directory of the Go file to the library's root. A relative path Go would resolve against the Go file's directory; no real one starts with `@`.
     */
    const val LIBRARY_LINE_BASE = "@gokt-library"

    /** P-198f: the files of [files] that carry a well-formed `@file:GoBuild` (P-126), such as the headers of a library's constrained sources. */
    fun constrainedFiles(files: List<Path>): Set<Path> = BuildTags.read(files, null).constraints.keys

    /** The Go package name of the Kotlin package [kotlin] in a multi-package build: its last segment, made a Go identifier (`gokt build`, S8-02; library mode, P-198d). */
    fun goPackageName(kotlin: String): String =
        kotlin.substringAfterLast('.').map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("").let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }.ifEmpty { "app" }

    /** P-198d: where package [kotlin] of a library compiled alone into [outDir] goes: `<outDir>/a/b`, imported as `$LIBRARY_IMPORT_PREFIX/a/b` (the layout of `gen/` under A). */
    fun libraryTarget(kotlin: String, outDir: Path): PackageTarget =
        PackageTarget("$LIBRARY_IMPORT_PREFIX/" + kotlin.replace('.', '/'), goPackageName(kotlin), outDir.resolve(kotlin.replace('.', '/')))

    /**
     * P-198d (ADR-0045 B'): compiles the library [sources] alone, in library mode: every Kotlin package is a Go package ([libraryTarget], import paths below [LIBRARY_IMPORT_PREFIX]),
     * named as in a program that has several packages (P-41 exports, `internal` exported), with the helpers that a program needs from the library made exactly for [demand]
     * ([gokotlin.backend.LibraryMode]) on top of what the library's files need; an empty demand makes none. With [LinePaths.RELATIVE] a source below [root] has the `//line` path
     * `$LIBRARY_LINE_BASE/<path below root>`. [headerDir]: also write the library header of every source there ([HeaderRequest] with [root] as the base), whose Go names are
     * those of this compile, the demanded helpers' included. Every class and function that a program can reach counts as reachable from Go (P-346 nil guards, ADR-0045 "Amended in P-198d" rule 7). [stubs] (Go bindings), [env] (of gofmt) and [resources] (`@GoEmbed`) as in [compile]. No program, no tests.
     * P-198e: [libraryHeaders] are the headers of the libraries this one depends on (as in [compile]; its [CompileResult.demands] is what it needs from them), [fixtureSources]
     * the test fixtures among [sources] (P-307: a `path:` library's in a test build; a use from a main source is an error, as in [compile]), [name] how messages name the
     * library (`path: ../lib`: a `@GoEmbed` that matches nothing names the dependency's resources, as under A).
     */
    fun compileLibrary(sources: List<Path>, outDir: Path, root: Path, demand: LibraryDemand = LibraryDemand(), headerDir: Path? = null, linePaths: LinePaths = LinePaths.RELATIVE, stubs: List<Path> = emptyList(), env: Map<String, String>? = null, resources: Path? = null, libraryHeaders: Map<Path, String> = emptyMap(), fixtureSources: Set<Path> = emptySet(), name: String? = null): CompileResult =
        compileSelections(sources, outDir, root, linePaths, stubs, "main", { libraryTarget(it, outDir) }, env, emptySet(), false, null, resources, emptyMap(), emptyMap(), null, fixtureSources, headerDir?.let { HeaderRequest(sources, root, it) }, demand, libraryHeaders, embedOwner = name)

    private fun compileSelections(sources: List<Path>, outDir: Path, root: Path?, linePaths: LinePaths, stubs: List<Path>, packageName: String, packages: ((String) -> PackageTarget)?, env: Map<String, String>?, testSources: Set<Path>, exportCheck: Boolean, marksDir: Path?, resources: Path?, libraryFiles: Map<Path, String>, libraryResources: Map<String, Path>, lineBase: Path?, fixtureSources: Set<Path>, header: HeaderRequest?, library: LibraryDemand?, libraryHeaders: Map<Path, String> = emptyMap(), libraryMarks: List<gokotlin.backend.codegen.GoNaming.ApiMark> = emptyList(), embedOwner: String? = null, closedWorld: Boolean = false): CompileResult {
        // P-401: the `@file:GoBuild` files of every selection, whose implementations no selection may take as the only one (ADR-0057); filled below
        var constrained: Set<String> = emptySet()
        var variants: gokotlin.backend.VariantDemand? = null
        // P-483: the printed Go of the files that the earlier selections of a program wrote, to tell a file whose Go depends on the selection (by source path)
        val writtenGo = HashMap<String, Pair<String, String>>()
        fun once(selected: List<Path>, emit: Set<String>?, headers: Map<Path, String> = libraryHeaders, selection: Boolean = false, collect: gokotlin.backend.VariantDemand? = null, label: String = "") = compileOnce(selected, outDir, root, linePaths, stubs, packageName, packages, env, testSources, exportCheck, marksDir, resources, emit, libraryFiles, libraryResources, lineBase, fixtureSources, header, library, headers, libraryMarks, embedOwner, selection, closedWorld, constrained, variants, collect, writtenGo.takeIf { selection }, label)
        if (libraryHeaders.isNotEmpty() && packages == null) return CompileResult(1, listOf("error: a compile against library headers needs a package map: every library is a Go package of its own"), emptyList())
        // `@file:GoBuild` (P-126, ADR-0042): files whose constraints exclude each other are compiled in separate passes, one per distinct selection of files.
        // P-198f: a library header keeps the `@file:GoBuild` of its source, so the headers take part in the selections as the library's sources did under A
        val headerPaths = libraryHeaders.keys.toList()
        val read = BuildTags.read(sources + headerPaths, root)
        if (read.problems.isNotEmpty()) return CompileResult(1, read.problems, emptyList())
        if (header != null) {
            header.sources.firstOrNull { it !in sources }?.let { return CompileResult(1, listOf("error: the library header names $it, which is not one of the compiled sources"), emptyList()) }
            header.sources.firstOrNull { !it.toAbsolutePath().normalize().startsWith(header.base.toAbsolutePath().normalize()) }?.let { return CompileResult(1, listOf("error: the library source $it is not below ${header.base}, the base of its header"), emptyList()) }
        }
        if (read.constraints.isEmpty()) return once(sources, null)
        constrained = read.constraints.keys.map { it.toString() }.toSet()
        val selections = BuildTags.selections(sources + headerPaths, read.constraints) ?: return CompileResult(1, listOf("error: the @GoBuild constraints of the project use more than ${BuildTags.MAX_VARIANTS} combinations of tags and platforms; use fewer different tags"), emptyList())
        val sourceSet = sources.toHashSet()
        val diagnostics = LinkedHashSet<String>()
        val files = ArrayList<Path>()
        val outputs = LinkedHashSet<Path>()
        val headerFiles = LinkedHashSet<Path>()
        val emitted = HashSet<String>()
        val marks = ArrayList<gokotlin.backend.codegen.GoNaming.ApiMark>()
        val demands = java.util.TreeMap<String, gokotlin.backend.LibraryDemand>()
        // P-198f: a demand key of a library is served when one pass serves it (a class or a default of one variant); null before the first pass
        var unserved: Map<String, String>? = null
        var closedStats: gokotlin.backend.ClosedWorld.Stats? = null
        var first = true
        // P-483: a file is written by the first selection that has it, and the files of another one may need a key struct, an erased interface or a default
        // helper in it: a compile of each selection that writes nothing collects what they need
        if (selections.size > 1) {
            val needed = gokotlin.backend.VariantDemand()
            for (sel in selections) once(sel.filter { it in sourceSet }, emptySet(), libraryHeaders.filterKeys { it in sel }, selection = true, collect = needed)
            variants = needed
        }
        for (sel in selections) {
            val constrained = sel.filter { it in read.constraints }.map { it.toString() }.filter { it !in emitted }.toSet()
            val r = once(sel.filter { it in sourceSet }, if (first) null else constrained, libraryHeaders.filterKeys { it in sel }, selection = selections.size > 1, label = BuildTags.describe(sel, read.constraints))
            for ((lib, d) in r.demands) demands[lib] = demands[lib]?.let { it + d } ?: d
            if (!r.ok) return CompileResult(r.exitCode, r.diagnostics + "note: while compiling the selection of @GoBuild files: ${BuildTags.describe(sel, read.constraints)}", r.files, r.internalError, demands = demands)
            diagnostics += r.diagnostics
            for (f in r.files) if (files.any { it == f }) return CompileResult(1, diagnostics.toList() + "error: two sources produce the same output file '${f.fileName}' (files with different @GoBuild constraints need different names)", files)
            files += r.files
            outputs += r.outputs
            headerFiles += r.headerFiles
            marks += r.apiMarks
            unserved = unserved?.filterKeys { it in r.unservedDemand } ?: r.unservedDemand
            r.closedWorld?.let { closedStats = closedStats?.plus(it) ?: it }
            emitted += sel.filter { it in read.constraints }.map { it.toString() }
            first = false
        }
        if (!unserved.isNullOrEmpty()) return CompileResult(1, diagnostics.toList() + unserved.values.map { "error: $it" }, emptyList(), demands = demands)
        // the header files in the order of the header's sources, as a compile without constraints returns them
        val headerOrder = header?.let { h -> h.sources.map { h.outDir.resolve(h.base.toAbsolutePath().normalize().relativize(it.toAbsolutePath().normalize()).toString()) } }.orEmpty()
        return CompileResult(0, diagnostics.toList(), files, outputs = outputs.toList(), headerFiles = headerFiles.sortedBy { headerOrder.indexOf(it) }, demands = demands, apiMarks = sortedMarks(marks), closedWorld = closedStats)
    }

    /**
     * P-483 (Q966): the Go of [file] differs between two selections of `@file:GoBuild` files ([written], [needed]: the printed Go and the selection it is of), but a
     * file has one Go file: a name or a default that one variant changes would not build, or would take the other variant's value.
     */
    private fun variantProblem(file: String, written: Pair<String, String>, needed: Pair<String, String>): String {
        fun code(text: String) = text.lines().filterNot { it.startsWith("//line ") }
        val a = code(written.first)
        val b = code(needed.first)
        val at = a.indices.firstOrNull { a[it] != b.getOrNull(it) } ?: a.size
        // a `//line` directive numbers the line after it, and the lines below count on
        var seen = -1
        var line: Int? = null
        var below = 0
        for (l in needed.first.lines()) {
            if (l.startsWith("//line ")) { line = l.substringAfterLast(".kt:", "").substringBefore(':').toIntOrNull(); below = 0 } else if (++seen == at) { line = line?.plus(below); break } else below++
        }
        return "$file${line?.let { ":$it" } ?: ""}: error: the Go of this file depends on which @file:GoBuild files are compiled with it: `${a.getOrNull(at)?.trim().orEmpty()}` with ${written.second}, " +
            "`${b.getOrNull(at)?.trim().orEmpty()}` with ${needed.second}. A source file is one Go file: give every variant the same Go names (@GoName), parameters and default " +
            "values, or constrain this file too"
    }

    /** The message of a compile whose only errors are in the sources of the standard library, or null when the user's sources have one too. */
    internal fun stdlibFailure(diagnostics: List<gokotlin.frontend.Diagnostic>): String? {
        val errors = diagnostics.filter { it.severity == Severity.ERROR }
        if (errors.isEmpty() || errors.any { it.file?.startsWith("<stdlib>/") != true }) return null
        return "internal error: the gokotlin standard library does not compile (a gokotlin bug, not a problem of your sources):\n" + errors.take(5).joinToString("\n") { it.render() }
    }

    /** [marks] without duplicates, in the order of [MARKS_FILE] (Kotlin package, name, mark). */
    private fun sortedMarks(marks: List<gokotlin.backend.codegen.GoNaming.ApiMark>): List<gokotlin.backend.codegen.GoNaming.ApiMark> =
        marks.distinctBy { Triple(it.mark, it.kotlinPackage, it.name) }.sortedWith(compareBy({ it.kotlinPackage }, { it.name }, { it.mark }))

    private fun compileOnce(sources: List<Path>, outDir: Path, root: Path?, linePaths: LinePaths, stubs: List<Path>, packageName: String, projectPackages: ((String) -> PackageTarget)?, env: Map<String, String>?, testSources: Set<Path>, exportCheck: Boolean, marksDir: Path?, resources: Path?, emit: Set<String>?, libraryFiles: Map<Path, String>, libraryResources: Map<String, Path>, lineBase: Path?, fixtureSources: Set<Path>, header: HeaderRequest?, library: LibraryDemand?, libraryHeaders: Map<Path, String> = emptyMap(), libraryMarks: List<gokotlin.backend.codegen.GoNaming.ApiMark> = emptyList(), embedOwner: String? = null, selection: Boolean = false, closedWorld: Boolean = false, constrained: Set<String> = emptySet(), variants: gokotlin.backend.VariantDemand? = null, collect: gokotlin.backend.VariantDemand? = null, writtenGo: MutableMap<String, Pair<String, String>>? = null, selectionName: String = ""): CompileResult {
        val packages = projectPackages?.let(::withExternalTests)
        // P-809: the main sources first, so that no pass meets a test before them; the Go of a main file is then the one of a build without the tests
        val ordered = sources.sortedBy { if (it in testSources) 2 else if (it in fixtureSources) 1 else 0 }
        val options = FrontendOptions(root = root, stubSources = stubs, headerSources = header?.sources.orEmpty(), libraryHeaders = libraryHeaders.keys.toList(), testSources = testSources, fixtureSources = fixtureSources)
        val fe = FrontendBridge.analyze(ordered, options)
        // stdlib diagnostics are not the user's business (Q28); the import messages and hints are the bridge's (P-199)
        val feLines = fe.diagnostics.filter { it.file?.startsWith("<stdlib>/") != true }
        if (fe !is FrontendResult.Success || fe.diagnostics.any { it.severity == Severity.ERROR && it.file?.startsWith("<stdlib>/") != true }) {
            // P-483 (Q202): a build that fails only inside the standard library would end without a word
            stdlibFailure(fe.diagnostics)?.let { return CompileResult(2, feLines.map { it.render() }, emptyList(), it) }
            return CompileResult(1, feLines.map { it.render() }, emptyList())
        }
        fun rel(f: String): String = runCatching { Path.of(f) }.getOrNull()?.takeIf { root != null && it.startsWith(root) }?.let { root!!.relativize(it).toString() } ?: f
        val rendered = feLines.map { it.render() }

        fun targetOf(f: org.jetbrains.kotlin.ir.declarations.IrFile): PackageTarget? = packages?.invoke(f.packageFqName.asString())
        fun dirOf(f: org.jetbrains.kotlin.ir.declarations.IrFile): Path = targetOf(f)?.dir ?: outDir
        val testNames = testSources.map { it.toString() }.toSet()
        // P-453: the external test packages; from here on such a file is in a package of its own, which [targetsOfAll] puts into the directory of the package under test
        val external = GoktDiagnostics()
        val internalUnexported = gokotlin.backend.ExternalTests.apply(fe.userFiles, testNames, packages?.let { m -> { k: String -> m(k).name } }, fe.headerFiles.isNotEmpty(), external)
        if (external.hasErrors) return CompileResult(1, rendered + external.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList())
        val names = HashSet<String>()
        for (f in fe.userFiles) {
            val file = goFileName(f.fileEntry.name, f.fileEntry.name in testNames)
            if (!names.add(dirOf(f).resolve(file).toString())) return CompileResult(1, rendered + "${rel(f.fileEntry.name)}: error: two sources produce the same output file '$file'", emptyList())
        }

        // P-198d: a library compiled alone has a package of its own for every file (the program's package is never one of them)
        if (library != null) fe.userFiles.firstOrNull { it.packageFqName.isRoot }?.let { return CompileResult(1, rendered + "${rel(it.fileEntry.name)}: error: a file of a library must declare a package", emptyList()) }
        val packageMap = packages?.let { m -> PackageMap { k -> m(k).let { GoPackage(it.importPath, it.name) } } }
        val diagnostics = GoktDiagnostics()
        val ctx = GoktContext(fe.irBuiltIns, diagnostics, library?.let { LibraryMode(it, packageMap!!, fe.userFiles, selection) })
        ctx.internalUnexported = internalUnexported
        ctx.variantDemand = variants
        // P-198c: a library header is a file the compiler wrote (`@file:gokotlin.internal.GoHeader`); its names are read before the lowerings, which keep the declarations' identity
        fe.headerFiles.firstOrNull { !gokotlin.backend.HeaderDeclarations.isHeaderFile(it) }?.let { return CompileResult(1, rendered + "${rel(it.fileEntry.name)}: error: not a gokotlin library header (no @file:gokotlin.internal.GoHeader): a library header is written by the library's compile", emptyList()) }
        val headerDecls = if (fe.headerFiles.isEmpty()) null else gokotlin.backend.HeaderDeclarations.read(fe.headerFiles)
        val headerLibraries = fe.headerFiles.associate { f -> f.fileEntry.name to (libraryHeaders.entries.firstOrNull { it.key.toFile().path == f.fileEntry.name }?.value ?: "") }
        // P-145: the frontend sees the project and its dependencies as one module; `internal` of a dependency must still be closed to the project (P-198c: also of a library header)
        if (libraryFiles.isNotEmpty() || headerLibraries.isNotEmpty()) {
            gokotlin.backend.LibraryBoundary.check(fe.userFiles, libraryFiles.mapKeys { it.key.toString() } + headerLibraries, diagnostics)
            if (diagnostics.hasErrors) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList())
        }
        // P-159 (GK-029): a test source is a `_test.go` file, which no other Go package sees; a use from another package is an error here, not in `go test`
        // P-296 (ADR-0052): a test fixture is an ordinary file that only a test build has; main sources must not use it, and it must not use a test
        val fixtureNames = fixtureSources.map { it.toString() }.toSet()
        if (packages != null || fixtureNames.isNotEmpty()) {
            gokotlin.backend.TestBoundary.check(fe.userFiles, testNames, { f -> packages?.invoke(f.packageFqName.asString())?.importPath ?: "" }, diagnostics, fixtureNames,
                fe.constReads.map { gokotlin.backend.TestBoundary.ConstRead(it.file, it.offset, it.home, it.name) })
            if (diagnostics.hasErrors) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList())
        }
        // P-293: a Kotlin Pair where a slog key-value function expects a key is a warning, at the Pair, before the inliner moves it
        gokotlin.backend.KeyValuePairs.check(fe.userFiles, diagnostics)
        // P-516: a byte position given to `take` / `drop`, which count characters
        gokotlin.backend.CharCountArguments.check(fe.userFiles, diagnostics)
        // P-407: a gokotlin.sql transaction whose block runs a single statement is a warning, at the call, before the inliner splices the block in
        gokotlin.backend.SingleStatementTransactions.check(fe.userFiles, diagnostics)
        // P-418: `!!` of a flag pointer before flag.parse() is a warning, at the `!!`
        gokotlin.backend.FlagDerefBeforeParse.check(fe.userFiles, diagnostics)
        // P-784: a library, an export and a module without a `main` have users that are not here
        if (library == null && !exportCheck && fe.userFiles.any { gokotlin.backend.hasMain(it, testNames) }) ctx.programFiles = fe.userFiles.map { it.fileEntry.name }.toSet() - libraryFiles.keys.map { it.toString() }.toSet()
        Phases.run(fe.irModule, ctx)
        // P-401 (ADR-0057): the closed world of a `--prod` compile, from the lowered IR of this compile's files; never in library mode or an export build (rules 3, 4),
        // and the types of the libraries compiled with the program are never closed (rule 6; a library compiled against by header is no file of this compile)
        val world = if (closedWorld && library == null && !exportCheck && !diagnostics.hasErrors) {
            gokotlin.backend.ClosedWorld.compute(fe.userFiles, libraryFiles.keys.map { it.toString() }.toSet(), testNames, fixtureNames, constrained, selection)
        } else null
        val toGo = IrToGo(diagnostics, packageName, packageMap, testNames, exportCheck, fe.sourceForms, ctx.library, world, variants, ctx.nullEquals, ctx.unusedInterfaces, ctx.interfaceUses, fixtureNames)
        val goFiles = if (diagnostics.hasErrors) emptyList() else toGo.generate(fe.userFiles, headerDecls, ctx.defaultHelpers)
        // P-483: the dry compile of a later selection ends here; its problems are reported by the compile that writes its files
        if (collect != null) {
            collect.keyClasses += toGo.needed.keyClasses
            collect.erasedClasses += toGo.needed.erasedClasses
            collect.defaults += toGo.needed.defaults
            collect.inlineAccess += ctx.inlineAccess
            collect.varargWrites += toGo.neededVarargWrites()
            collect.companionStarts += toGo.needed.companionStarts
            collect.memberEffects += ctx.memberEffects.records()
            collect.usedInterfaces += ctx.usedInterfaces
            collect.nullEquals += gokotlin.backend.lower.NullEqualsLowering.names(ctx)
            collect.catchingFunctions += ctx.catchingFunctions.values.flatten()
            return CompileResult(0, emptyList(), emptyList())
        }
        // P-198c: the demand of the program on each library, by library name (a Kotlin package belongs to one library)
        val demands = java.util.TreeMap<String, gokotlin.backend.LibraryDemand>()
        toGo.demand?.let { byPackage ->
            val libraryOfPackage = fe.headerFiles.associate { it.packageFqName.asString() to headerLibraries.getValue(it.fileEntry.name) }
            for ((pkg, d) in byPackage) libraryOfPackage[pkg]?.let { lib -> demands[lib] = demands[lib]?.let { it + d } ?: d }
        }
        if (diagnostics.hasErrors) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList(), demands = demands)

        if (packages != null) packageProblem(fe.userFiles, goFiles, packages)?.let { return CompileResult(1, rendered + it, emptyList()) }
        // a file with a `@Test` function is a test file although nobody said so: its name is known only now
        val outNames = HashSet<String>()
        for ((f, g) in fe.userFiles.zip(goFiles)) {
            val file = goFileName(f.fileEntry.name, g.test)
            if (!outNames.add(dirOf(f).resolve(file).toString())) return CompileResult(1, rendered + "${rel(f.fileEntry.name)}: error: two sources produce the same output file '$file'", emptyList())
        }
        // `@GoEmbed` (P-117): the patterns must match; the files are copied after the Go files are written. A declaration in a library resolves against that library's resources (P-175).
        val libraryOfFile = libraryFiles.mapKeys { it.key.toString() }
        val embedCopies = java.util.TreeMap<String, Triple<Path, Path, java.util.TreeSet<String>>>() // package dir -> (dir, resources dir, files)
        val embedProblems = ArrayList<String>()
        for (e in toGo.embeds) {
            val library = libraryOfFile[e.file]
            val from = if (library != null) libraryResources[library] else resources
            // P-198e: a library compiled alone resolves against its own resources, which messages name as the dependency's
            val found = Embeds.resolve(from, e.patterns, library ?: embedOwner)
            if (found.problem != null) { embedProblems += "${rel(e.file)}:${e.line}:${e.col}: error: ${found.problem}"; continue }
            if (e.kind != "fs" && found.files.size != 1) { embedProblems += "${rel(e.file)}:${e.line}:${e.col}: error: @GoEmbed of a ${if (e.kind == "string") "String" else "ByteArray"} embeds one file, '${e.patterns.single()}' matches ${found.files.size}: ${found.files.joinToString()} (go.embed.FS embeds several)"; continue }
            val dir = packages?.invoke(e.kotlinPackage)?.dir ?: outDir
            // one Go package belongs to one project (a Kotlin package in two of them is an error, ADR-0045 #5), so one directory has one resources directory
            embedCopies.getOrPut(dir.toString()) { Triple(dir, from!!, java.util.TreeSet()) }.third += found.files
        }
        if (embedProblems.isNotEmpty()) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() } + embedProblems, emptyList())
        val rootAbs = root?.toAbsolutePath()?.normalize()
        val outAbs = outDir.toAbsolutePath().normalize()
        /** The `//line` path of [f] as written in a Go file of [goDir]: relative to that directory when the source lies below the root, else absolute. */
        fun linePath(f: String, goDir: Path): String {
            val abs = runCatching { Path.of(f).toAbsolutePath().normalize() }.getOrNull() ?: return f
            // P-198d: a library compiled alone does not know where its Go will lie; the copy into a program rewrites the placeholder (P-198e)
            if (library != null && linePaths == LinePaths.RELATIVE && rootAbs != null && abs.startsWith(rootAbs)) return LIBRARY_LINE_BASE + "/" + rootAbs.relativize(abs).toString().replace('\\', '/')
            val shown = if (linePaths == LinePaths.RELATIVE && rootAbs != null && abs.startsWith(rootAbs)) {
                val dir = if (lineBase != null) lineBase.toAbsolutePath().normalize().resolve(outAbs.relativize(goDir)).normalize() else goDir
                runCatching { dir.relativize(abs) }.getOrDefault(abs)
            } else abs
            return shown.toString().replace('\\', '/')
        }
        val written = ArrayList<Path>()
        val gofmt = Gofmt(env = env)
        for ((irFile, goFile) in fe.userFiles.zip(goFiles)) {
            // a later pass of a @GoBuild project writes only the constrained files that no earlier pass wrote
            val skipped = emit != null && irFile.fileEntry.name !in emit
            if (skipped && writtenGo == null) continue
            val target = dirOf(irFile).resolve(goFileName(irFile.fileEntry.name, goFile.test))
            val goDir = target.toAbsolutePath().normalize().parent
            val printer = Printer(if (linePaths == LinePaths.NONE) LineDirectivePolicy.None else LineDirectivePolicy.onChange { linePath(it, goDir) })
            val printed = printer.print(goFile)
            // P-483: a file that an earlier selection wrote must be the file this selection needs
            val earlier = writtenGo?.get(irFile.fileEntry.name)
            if (earlier != null && earlier.first != printed) return CompileResult(1, rendered + variantProblem(rel(irFile.fileEntry.name), earlier, printed to selectionName), emptyList())
            if (skipped) continue
            writtenGo?.put(irFile.fileEntry.name, printed to selectionName)
            // P-426 test hook: GOKT_TEST_INVALID_GO=1 makes the compiler "emit" Go that parses but does not type-check, in the first file only, to prove that `gokt build` reports it
            val raw = if (written.isEmpty() && (env ?: System.getenv())[INVALID_GO_HOOK] == "1" && !goFile.test) printed + "\nvar gokt_test_invalid_go int = \"not an int\"\n" else printed
            val text = try {
                gofmt.format(raw)
            } catch (e: GofmtException) {
                OutputFiles.write(target, raw) // dump what we printed so the bug can be inspected
                return CompileResult(2, rendered, written, "internal error: gofmt rejected the generated ${target.fileName}: ${e.message}")
            }
            OutputFiles.write(target, text) // an unchanged file keeps its time: gen/ is a source root of the IDE (P-188)
            written.add(target)
        }
        val outputs = ArrayList<Path>(written)
        // P-198e: the marks of the libraries the program is compiled against by header go into the program's file, as under A where they were one compile
        if (packages != null) writeMarks(marksDir ?: outDir, sortedMarks(toGo.apiMarks + libraryMarks), packages)?.let(outputs::add)
        for ((dir, from, files) in embedCopies.values) outputs.addAll(Embeds.copy(from, files, dir))
        val headerFiles = if (header != null) writeHeader(header, fe.header, toGo, ctx, emit, fe.userFiles.associateBy { it.fileEntry.name }) else emptyList()
        return CompileResult(0, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, written, outputs = outputs, headerFiles = headerFiles, demands = demands, apiMarks = toGo.apiMarks,
            unservedDemand = ctx.library?.unserved.orEmpty(), closedWorld = world?.stats)
    }

    /**
     * P-198b: writes the [header] of the frontend with the Go names that this compile's naming chose ([IrToGo.headerNames]), one file per library source at its path below
     * [HeaderRequest.base]; an unchanged file keeps its time. Returns the files in source order. [emit] (P-198f): a later pass of a `@file:GoBuild` project writes the header of
     * the sources whose Go it writes only, so that a header's Go names are those of the Go that is written.
     */
    private fun writeHeader(request: HeaderRequest, header: gokotlin.frontend.LibraryHeader?, toGo: IrToGo, ctx: GoktContext, emit: Set<String>?, irFiles: Map<String, org.jetbrains.kotlin.ir.declarations.IrFile>): List<Path> {
        val files = header?.files ?: return emptyList()
        val base = request.base.toAbsolutePath().normalize()
        val bySource = files.associateBy { it.source }
        val kept = files.flatMapTo(HashSet()) { it.declarations }
        return request.sources.mapNotNull { src ->
            if (emit != null && src.toString() !in emit) return@mapNotNull null
            val f = bySource[src.toFile().path] ?: return@mapNotNull null
            val target = request.outDir.resolve(base.relativize(src.toAbsolutePath().normalize()).toString())
            val effects = irFiles[src.toFile().path]?.let { ir -> ctx.memberEffects.records(ir) { it in kept } + gokotlin.backend.lower.NullEqualsLowering.records(ir, ctx) { it in kept } + ctx.catchingFunctions[ir].orEmpty() + gokotlin.backend.TypeMapper.ownEqualsClasses(listOf(ir)).map { it.record() } }.orEmpty() // P-693, P-712, P-710
            OutputFiles.write(target, f.text({ d -> toGo.headerNames(d, ctx.defaultHelpers, ctx.boundCasts) }, effects))
            target
        }
    }

    /** The name of the sidecar that tells `gokt-api` which exported names are `internal` or `protected` (P-43); it lives next to the generated packages and is copied into an exported tree (P-44). */
    const val MARKS_FILE = ".gokt-marks"

    /** The environment variable of the test hook that makes the first written Go file not type-check (P-426); not documented for users. */
    const val INVALID_GO_HOOK = "GOKT_TEST_INVALID_GO"

    /**
     * Writes `<outDir>/.gokt-marks`: one line `<mark> <package directory relative to outDir> <Go name>` per internal / protected export (`internal shapes Counter.Hidden`), sorted;
     * nothing is written when there are none (a library of one package has none). The file is Go-side input of `gokt-api`, which has no Kotlin to ask. Returns the file, null when
     * there are no marks.
     */
    private fun writeMarks(outDir: Path, marks: List<gokotlin.backend.codegen.GoNaming.ApiMark>, packages: (String) -> PackageTarget): Path? {
        if (marks.isEmpty()) return null
        val text = buildString {
            appendLine("# gokt api marks v1: <internal|protected> <package directory> <Go name>; read by gokt api-dump / api-check")
            for (m in marks) {
                val dir = outDir.toAbsolutePath().normalize().relativize(packages(m.kotlinPackage).dir.toAbsolutePath().normalize()).toString().replace('\\', '/').ifEmpty { "." }
                appendLine("${m.mark} $dir ${m.name}")
            }
        }
        return outDir.resolve(MARKS_FILE).also { OutputFiles.write(it, text) }
    }

    /** [packages] with the external test package of a Kotlin package (P-453): the directory of the package under test, the Go name with `_test`, an import path that no file names. */
    private fun withExternalTests(packages: (String) -> PackageTarget): (String) -> PackageTarget = { k ->
        if (!gokotlin.backend.ExternalTests.isExternal(k)) packages(k)
        else packages(gokotlin.backend.ExternalTests.base(k)).let { PackageTarget(it.importPath + " [external test]", it.name + "_test", it.dir) }
    }

    /**
     * The first dependency problem between the generated packages: a package that imports `main`, or a cycle (packages and files in sorted order, so the report is the same
     * on every run). Null when there is none.
     */
    private fun packageProblem(files: List<org.jetbrains.kotlin.ir.declarations.IrFile>, goFiles: List<gokotlin.goast.GoFile>, packages: (String) -> PackageTarget): String? {
        val byPath = java.util.TreeMap<String, String>() // import path -> Kotlin package
        for (f in files) byPath[packages(f.packageFqName.asString()).importPath] = f.packageFqName.asString()
        val edges = java.util.TreeMap<String, java.util.TreeSet<String>>()
        for ((f, g) in files.zip(goFiles)) {
            val from = f.packageFqName.asString()
            val into = edges.getOrPut(from) { java.util.TreeSet() }
            for (i in g.imports) byPath[i.path]?.takeIf { it != from }?.let { into += it }
        }
        fun show(p: String) = gokotlin.backend.ExternalTests.base(p).ifEmpty { "<default package>" } + if (gokotlin.backend.ExternalTests.isExternal(p)) " (external tests)" else ""
        for ((from, tos) in edges) for (to in tos) if (packages(to).name == "main") {
            return "error: package ${show(from)} uses package ${show(to)}, the program's `main` package, which Go cannot import: move the shared declarations into another package"
        }
        val state = HashMap<String, Int>() // lookups only: 1 = on the stack, 2 = done
        val stack = ArrayList<String>()
        fun visit(p: String): List<String>? {
            when (state[p]) { 1 -> return stack.dropWhile { it != p } + p; 2 -> return null }
            state[p] = 1; stack += p
            for (q in edges[p].orEmpty()) visit(q)?.let { return it }
            stack.removeLast(); state[p] = 2
            return null
        }
        // P-453: a cycle that only a test closes has a second way out
        val tests = goFiles.any { it.test }
        for (p in edges.keys) visit(p)?.let { return "error: Kotlin packages depend on each other (${it.joinToString(" -> ") { q -> show(q) }}); Go forbids import cycles: move the shared declarations into a third package" + if (tests) " (a test file that closes the cycle can be in the external test package: @file:GoExternalTest)" else "" }
        return null
    }

    /** `dir/Hello.kt` -> `Hello.go`; a [test] file (P-45) is `Hello_test.go` (a name that already ends in `_test` is kept: `hello_test.kt` -> `hello_test.go`). */
    fun goFileName(ktPath: String, test: Boolean = false): String {
        val base = ktPath.substringAfterLast('/').substringBeforeLast('.')
        return (if (test && !base.endsWith("_test")) base + "_test" else base) + ".go"
    }
}

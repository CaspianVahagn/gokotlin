package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.IrToGo
import gokotlin.backend.codegen.GoPackage
import gokotlin.backend.codegen.PackageMap
import gokotlin.backend.Phases
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import gokotlin.frontend.LibraryNames
import gokotlin.frontend.Severity
import gokotlin.goast.Gofmt
import gokotlin.goast.GofmtException
import gokotlin.goast.LineDirectivePolicy
import gokotlin.goast.Printer
import java.nio.file.Files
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
) {
    val ok: Boolean get() = exitCode == 0
}

/** Where one Kotlin package is generated (S8-02): the Go [importPath] others use, the package clause [name] and the output directory [dir]. */
class PackageTarget(val importPath: String, val name: String, val dir: Path)

/** How `//line` directives spell the `.kt` path (Q3, docs/debugging.md); [NONE] writes none (`gokt export --no-line`, P-44, ADR-0030 #11). */
enum class LinePaths { RELATIVE, ABSOLUTE, NONE }

/**
 * P-60: `import go.compress.nosuch.newReader as r` or a qualified `go.nosuch.f()` whose package the binder did not bind leaves the frontend with `Unresolved reference 'go'` (an import) or `Function invocation 'go(...)' expected` (a call) at the
 * `go` of the name, which says nothing about the cause: the message names the Go path instead (same position).
 */
internal fun unboundGoPackage(d: gokotlin.frontend.Diagnostic, root: Path?): gokotlin.frontend.Diagnostic {
    if (d.severity != Severity.ERROR || d.file == null || d.line <= 0 || !(d.message.startsWith("Unresolved reference 'go'") || d.message.startsWith("Function invocation 'go(...)' expected"))) return d
    val path = runCatching { Path.of(d.file).let { if (it.isAbsolute || root == null) it else root.resolve(it) } }.getOrNull() ?: return d
    val line = runCatching { java.nio.file.Files.readAllLines(path).getOrNull(d.line - 1) }.getOrNull() ?: return d
    val name = Regex("""^go\.((?:[\w`]+\.)*[\w`]+)""").find(line.substring(minOf(maxOf(d.col - 1, 0), line.length)))?.value ?: return d
    return d.copy(message = "the Go package of '$name' is not bound: no package of the standard library or of a module in go.mod is a prefix of this name (a misspelled package, or a module that go.mod does not require)")
}

/** [unboundGoPackage] for all of [ds]; the other errors that the frontend reports at or after the same position of that line (`No value passed for parameter 'block'`, `Unresolved reference 'nosuch' on receiver of type 'Unit'` for the `go(...)` of a call) are consequences and dropped. */
internal fun unboundGoPackages(ds: List<gokotlin.frontend.Diagnostic>, root: Path?): List<gokotlin.frontend.Diagnostic> {
    val mapped = ds.map { unboundGoPackage(it, root) }
    val at = mapped.filterIndexed { i, d -> d !== ds[i] }
    if (at.isEmpty()) return ds
    return mapped.filterIndexed { i, d -> d !== ds[i] || at.none { a -> a.file == d.file && a.line == d.line && a.col <= d.col } }
}

/**
 * P-165 (GK-028): `import go.crypto.sha256` names a Go package as a qualifier, which gokotlin does not have (a Go package is imported with `.*` or by member). The frontend
 * says `Packages cannot be imported.` at the import and `Unresolved reference 'sha256'` at each use: the import gets the message with the two forms that work, and the
 * unresolved uses of the name in the same file are its consequences, so they are dropped.
 */
internal fun goPackageImports(ds: List<gokotlin.frontend.Diagnostic>, root: Path?): List<gokotlin.frontend.Diagnostic> {
    val imports = HashSet<Pair<String?, String>>() // (file, last segment of the Go path)
    val mapped = ds.map { d ->
        if (d.severity != Severity.ERROR || d.file == null || d.line <= 0 || !d.message.startsWith("Packages cannot be imported")) return@map d
        val path = runCatching { Path.of(d.file).let { if (it.isAbsolute || root == null) it else root.resolve(it) } }.getOrNull() ?: return@map d
        val line = runCatching { java.nio.file.Files.readAllLines(path).getOrNull(d.line - 1) }.getOrNull() ?: return@map d
        val go = Regex("""^\s*import\s+(go(?:\.[\w`]+)+)\s*$""").find(line)?.groupValues?.get(1) ?: return@map d
        imports += d.file to go.substringAfterLast('.')
        d.copy(message = "Go packages are imported with .* or by member: import $go.* or import $go.<member>")
    }
    if (imports.isEmpty()) return mapped
    return mapped.filterNot { d -> d.file != null && imports.any { (file, name) -> file == d.file && d.message.startsWith("Unresolved reference '$name'") } }
}

/**
 * P-148 (GK-004): `Unresolved reference 'GoTags'.` where `GoTags` is a public top-level declaration of a `gokotlin.*` library package (the annotations of `gokotlin`, the
 * `gokotlin.http` DSL) says which import brings it in: `... (import gokotlin.GoTags)`. A name that two packages declare gets both imports. P-162: a name that moved from a library to a
 * Go binding (`background`) gets the binding's import (`import go.context.background`). P-180 (GK-044): the last name of an import directive that a default-imported package of the stdlib
 * declares (`import gokotlin.concurrent.Chan`; `Chan`, `go`, `defer`, `select` are in package `kotlin`) says that it needs no import ([root] resolves a relative [d] file to read the
 * line). Other messages are unchanged.
 */
internal fun unresolvedLibraryName(d: gokotlin.frontend.Diagnostic, root: Path? = null): gokotlin.frontend.Diagnostic {
    if (d.severity != Severity.ERROR) return d
    val name = Regex("""^Unresolved reference '(\w+)'\.$""").find(d.message)?.groupValues?.get(1) ?: return d
    defaultImportedName(d, name, root)?.let { return d.copy(message = "${d.message} ($it)") }
    val packages = LibraryNames.packagesOf(name).ifEmpty { LibraryNames.goPackagesOf(name) }
    if (packages.isEmpty()) return d
    return d.copy(message = "${d.message} (" + packages.joinToString(" or ") { "import $it.$name" } + ")")
}

/**
 * P-180: the hint for an unresolved [name] that is the last name of the import directive on the line of [d] and that a default-imported package declares
 * (`Chan is in package kotlin, which every file imports: no import needed`; with an alias the import that works), or null.
 */
private fun defaultImportedName(d: gokotlin.frontend.Diagnostic, name: String, root: Path?): String? {
    val pkg = LibraryNames.defaultImportPackageOf(name) ?: return null
    if (d.file == null || d.line <= 0) return null
    val path = runCatching { Path.of(d.file).let { if (it.isAbsolute || root == null) it else root.resolve(it) } }.getOrNull() ?: return null
    val line = runCatching { java.nio.file.Files.readAllLines(path).getOrNull(d.line - 1) }.getOrNull() ?: return null
    val import = Regex("""^\s*import\s+(?:[\w`]+\.)+`?(\w+)`?(?:\s+as\s+(\w+))?\s*;?\s*$""").find(line) ?: return null
    val last = import.groups[1] ?: return null
    // the unresolved name is the imported one, not a package segment before it (`import gokotlin.nosuch.Chan`)
    if (last.value != name || last.range.first != d.col - 1) return null
    val alias = import.groups[2]?.value
    return "$name is in package $pkg, which every file imports: " + if (alias != null) "import $pkg.$name as $alias" else "no import needed"
}

/** The compile sequence of spec 01-pipeline.md: analyze, lower, generate, print, gofmt, write. Deterministic. */
object Driver {
    /**
     * Compiles [sources] into `<outDir>/<kt basename>.go`, all in Go package `main` (package mapping is S1-10 / S8-01).
     * Paths in diagnostics and (with [LinePaths.RELATIVE]) in `//line` directives are rendered relative to [root] when
     * the source lies below it, with forward slashes; [LinePaths.ABSOLUTE] writes absolute paths (machine specific). [stubs] are the Go binding stubs of
     * `StubGenerator` (S5-04): analysed with the program, no Go is generated for them. [packageName] is the Go package of every written file (`gokt build`, S8-01).
     * With [packages] (S8-02) every Kotlin package is a Go package of its own: [packages] tells where, files are written into `PackageTarget.dir` (created), [outDir] is unused,
     * and a dependency cycle between packages, or a use of the `main` package by another, is a diagnostic (Go has no import cycles and cannot import `main`).
     * [env] is the environment of `gofmt` (null: the one of this process; a warm compiler passes the one of the request, P-49).
     * [testSources] (P-45) are the Kotlin tests: they, and every file with a `@Test` function, are written as `<name>_test.go` (`GoFile.test`), which `go test` compiles with the
     * package and `go build` leaves out; two sources that would produce the same file name are an error. With [packages], a use of a test declaration from another Go package is an error
     * (P-159, [gokotlin.backend.TestBoundary]): `go test` would not find it.
     * [exportCheck] (P-37, ADR-0030 #3): the program is a library whose exported Go names are a promise; an exported overload or an exported name that the compiler had to number
     * (`Show_Int`, `Counter_2`) is an error with `@GoName` as the fix. Off for a normal build (the mangling stays, no error).
     * [marksDir] (P-43): where [MARKS_FILE] is written when the packages have `internal` or `protected` exports (`gen/` of the project; default [outDir]).
     * [libraryFiles] (P-145, ADR-0045): the sources of the gokotlin libraries the project depends on, each with the name of its library. They are compiled like the project's own files; a use of an `internal`
     * declaration of one of them in a file of the project is an error ([gokotlin.backend.LibraryBoundary]).
     * [resources] (P-117, ADR-0041): the directory the patterns of `@GoEmbed` are resolved against; the matched files are copied below the directory of the Go package of the declaration. Null: no resources (a pattern matches nothing).
     * [libraryResources] (P-175): the resources directory of each library of [libraryFiles], by library name: a `@GoEmbed` in a file of a library is resolved against the resources of the project that
     * declares it, not against [resources]; its files are copied below the library package's directory like the project's own.
     */
    fun compile(sources: List<Path>, outDir: Path, root: Path? = null, linePaths: LinePaths = LinePaths.RELATIVE, stubs: List<Path> = emptyList(), packageName: String = "main", packages: ((String) -> PackageTarget)? = null, env: Map<String, String>? = null, testSources: Set<Path> = emptySet(), exportCheck: Boolean = false, marksDir: Path? = null, resources: Path? = null, libraryFiles: Map<Path, String> = emptyMap(), libraryResources: Map<String, Path> = emptyMap()): CompileResult {
        fun once(selected: List<Path>, emit: Set<String>?) = compileOnce(selected, outDir, root, linePaths, stubs, packageName, packages, env, testSources, exportCheck, marksDir, resources, emit, libraryFiles, libraryResources)
        // `@file:GoBuild` (P-126, ADR-0042): files whose constraints exclude each other are compiled in separate passes, one per distinct selection of files
        val read = BuildTags.read(sources, root)
        if (read.problems.isNotEmpty()) return CompileResult(1, read.problems, emptyList())
        if (read.constraints.isEmpty()) return once(sources, null)
        val selections = BuildTags.selections(sources, read.constraints) ?: return CompileResult(1, listOf("error: the @GoBuild constraints of the project use more than ${BuildTags.MAX_VARIANTS} combinations of tags and platforms; use fewer different tags"), emptyList())
        val diagnostics = LinkedHashSet<String>()
        val files = ArrayList<Path>()
        val emitted = HashSet<String>()
        var first = true
        for (sel in selections) {
            val constrained = sel.filter { it in read.constraints }.map { it.toString() }.filter { it !in emitted }.toSet()
            val r = once(sel, if (first) null else constrained)
            if (!r.ok) return CompileResult(r.exitCode, r.diagnostics + "note: while compiling the selection of @GoBuild files: ${BuildTags.describe(sel, read.constraints)}", r.files, r.internalError)
            diagnostics += r.diagnostics
            for (f in r.files) if (files.any { it == f }) return CompileResult(1, diagnostics.toList() + "error: two sources produce the same output file '${f.fileName}' (files with different @GoBuild constraints need different names)", files)
            files += r.files
            emitted += sel.filter { it in read.constraints }.map { it.toString() }
            first = false
        }
        return CompileResult(0, diagnostics.toList(), files)
    }

    private fun compileOnce(sources: List<Path>, outDir: Path, root: Path?, linePaths: LinePaths, stubs: List<Path>, packageName: String, packages: ((String) -> PackageTarget)?, env: Map<String, String>?, testSources: Set<Path>, exportCheck: Boolean, marksDir: Path?, resources: Path?, emit: Set<String>?, libraryFiles: Map<Path, String>, libraryResources: Map<String, Path>): CompileResult {
        val fe = FrontendBridge.analyze(sources, FrontendOptions(root = root, stubSources = stubs))
        // stdlib diagnostics are not the user's business (Q28)
        val feLines = fe.diagnostics.filter { it.file?.startsWith("<stdlib>/") != true }.let { unboundGoPackages(it, root) }.let { goPackageImports(it, root) }.map { unresolvedLibraryName(it, root) }
        if (fe !is FrontendResult.Success || fe.diagnostics.any { it.severity == Severity.ERROR && it.file?.startsWith("<stdlib>/") != true }) {
            return CompileResult(1, feLines.map { it.render() }, emptyList())
        }
        fun rel(f: String): String = runCatching { Path.of(f) }.getOrNull()?.takeIf { root != null && it.startsWith(root) }?.let { root!!.relativize(it).toString() } ?: f
        val rendered = feLines.map { it.render() }

        fun targetOf(f: org.jetbrains.kotlin.ir.declarations.IrFile): PackageTarget? = packages?.invoke(f.packageFqName.asString())
        fun dirOf(f: org.jetbrains.kotlin.ir.declarations.IrFile): Path = targetOf(f)?.dir ?: outDir
        val testNames = testSources.map { it.toString() }.toSet()
        val names = HashSet<String>()
        for (f in fe.userFiles) {
            val file = goFileName(f.fileEntry.name, f.fileEntry.name in testNames)
            if (!names.add(dirOf(f).resolve(file).toString())) return CompileResult(1, rendered + "${rel(f.fileEntry.name)}: error: two sources produce the same output file '$file'", emptyList())
        }

        val diagnostics = GoktDiagnostics()
        val ctx = GoktContext(fe.irBuiltIns, diagnostics)
        // P-145: the frontend sees the project and its dependencies as one module; `internal` of a dependency must still be closed to the project
        if (libraryFiles.isNotEmpty()) {
            gokotlin.backend.LibraryBoundary.check(fe.userFiles, libraryFiles.mapKeys { it.key.toString() }, diagnostics)
            if (diagnostics.hasErrors) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList())
        }
        // P-159 (GK-029): a test source is a `_test.go` file, which no other Go package sees; a use from another package is an error here, not in `go test`
        if (packages != null) {
            gokotlin.backend.TestBoundary.check(fe.userFiles, testNames, { f -> packages(f.packageFqName.asString()).importPath }, diagnostics)
            if (diagnostics.hasErrors) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList())
        }
        Phases.run(fe.irModule, ctx)
        val toGo = IrToGo(diagnostics, packageName, packages?.let { m -> PackageMap { k -> m(k).let { GoPackage(it.importPath, it.name) } } }, testNames, exportCheck)
        val goFiles = if (diagnostics.hasErrors) emptyList() else toGo.generate(fe.userFiles)
        if (diagnostics.hasErrors) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList())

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
            val found = Embeds.resolve(from, e.patterns, library)
            if (found.problem != null) { embedProblems += "${rel(e.file)}:${e.line}:${e.col}: error: ${found.problem}"; continue }
            if (e.kind != "fs" && found.files.size != 1) { embedProblems += "${rel(e.file)}:${e.line}:${e.col}: error: @GoEmbed of a ${if (e.kind == "string") "String" else "ByteArray"} embeds one file, '${e.patterns.single()}' matches ${found.files.size}: ${found.files.joinToString()} (go.embed.FS embeds several)"; continue }
            val dir = packages?.invoke(e.kotlinPackage)?.dir ?: outDir
            // one Go package belongs to one project (a Kotlin package in two of them is an error, ADR-0045 #5), so one directory has one resources directory
            embedCopies.getOrPut(dir.toString()) { Triple(dir, from!!, java.util.TreeSet()) }.third += found.files
        }
        if (embedProblems.isNotEmpty()) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() } + embedProblems, emptyList())
        fun linePath(f: String): String {
            val abs = runCatching { Path.of(f).toAbsolutePath().normalize() }.getOrNull() ?: return f
            val shown = if (linePaths == LinePaths.RELATIVE && root != null && abs.startsWith(root.toAbsolutePath().normalize())) root.toAbsolutePath().normalize().relativize(abs) else abs
            return shown.toString().replace('\\', '/')
        }
        val printer = Printer(if (linePaths == LinePaths.NONE) LineDirectivePolicy.None else LineDirectivePolicy.onChange(::linePath))
        val written = ArrayList<Path>()
        val gofmt = Gofmt(env = env)
        for ((irFile, goFile) in fe.userFiles.zip(goFiles)) {
            // a later pass of a @GoBuild project writes only the constrained files that no earlier pass wrote
            if (emit != null && irFile.fileEntry.name !in emit) continue
            val target = dirOf(irFile).resolve(goFileName(irFile.fileEntry.name, goFile.test))
            Files.createDirectories(target.parent)
            val raw = printer.print(goFile)
            val text = try {
                gofmt.format(raw)
            } catch (e: GofmtException) {
                Files.writeString(target, raw) // dump what we printed so the bug can be inspected
                return CompileResult(2, rendered, written, "internal error: gofmt rejected the generated ${target.fileName}: ${e.message}")
            }
            Files.writeString(target, text)
            written.add(target)
        }
        if (packages != null) writeMarks(marksDir ?: outDir, toGo.apiMarks, packages)
        for ((dir, from, files) in embedCopies.values) Embeds.copy(from, files, dir)
        return CompileResult(0, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, written)
    }

    /** The name of the sidecar that tells `gokt-api` which exported names are `internal` or `protected` (P-43); it lives next to the generated packages and is copied into an exported tree (P-44). */
    const val MARKS_FILE = ".gokt-marks"

    /**
     * Writes `<outDir>/.gokt-marks`: one line `<mark> <package directory relative to outDir> <Go name>` per internal / protected export (`internal shapes Counter.Hidden`), sorted;
     * nothing is written when there are none (a library of one package has none). The file is Go-side input of `gokt-api`, which has no Kotlin to ask.
     */
    private fun writeMarks(outDir: Path, marks: List<gokotlin.backend.codegen.GoNaming.ApiMark>, packages: (String) -> PackageTarget) {
        if (marks.isEmpty()) return
        val text = buildString {
            appendLine("# gokt api marks v1: <internal|protected> <package directory> <Go name>; read by gokt api-dump / api-check")
            for (m in marks) {
                val dir = outDir.toAbsolutePath().normalize().relativize(packages(m.kotlinPackage).dir.toAbsolutePath().normalize()).toString().replace('\\', '/').ifEmpty { "." }
                appendLine("${m.mark} $dir ${m.name}")
            }
        }
        Files.createDirectories(outDir)
        Files.writeString(outDir.resolve(MARKS_FILE), text)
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
        fun show(p: String) = p.ifEmpty { "<default package>" }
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
        for (p in edges.keys) visit(p)?.let { return "error: Kotlin packages depend on each other (${it.joinToString(" -> ") { q -> show(q) }}); Go forbids import cycles: move the shared declarations into a third package" }
        return null
    }

    /** `dir/Hello.kt` -> `Hello.go`; a [test] file (P-45) is `Hello_test.go` (a name that already ends in `_test` is kept: `hello_test.kt` -> `hello_test.go`). */
    fun goFileName(ktPath: String, test: Boolean = false): String {
        val base = ktPath.substringAfterLast('/').substringBeforeLast('.')
        return (if (test && !base.endsWith("_test")) base + "_test" else base) + ".go"
    }
}

import go.path.filepath.clean
import go.path.filepath.isAbs
import go.path.filepath.join

/**
 * P-493: the `rt` that `go.mod` of a project requires against the compiler that writes its Go. The generated code calls functions of the `rt` of its own version, so an older
 * one is an error before the compile (it was "the generated Go does not type-check"); a newer one is a warning, `rt` keeps what an older compiler calls.
 */
class RtMismatch(val older: Boolean, val message: String)

/** The mismatch of [required] (`go.mod`) and [compiler] (both Go versions, `vX.Y.Z`), or null for the same version. */
fun compareRt(required: String, compiler: String): RtMismatch? {
    val c = compareVersions(required, compiler)
    if (c == 0) return null
    val get = "go get $RT_MODULE@$compiler"
    return if (c < 0) RtMismatch(true, "go.mod requires $RT_MODULE $required, older than this compiler (gokotlin $compiler): run `$get`")
    else RtMismatch(false, "go.mod requires $RT_MODULE $required, newer than this compiler (gokotlin $compiler): update gokt, or run `$get`")
}

/**
 * Says a mismatch of the project in [root] with the compiler [compiler]; false when the build must stop. Nothing is checked where `rt` is a local checkout (a `replace`, or a
 * `go.work` that has it) and where `go.mod` does not require it. The `require` line is the version that Go selects: it is at least what the dependencies require.
 */
fun checkRtVersion(root: String, compiler: String, gowork: String): Boolean {
    val goMod = join(root, "go.mod")
    if (!isRegularFile(goMod)) return true
    val rt = readRtRequire(readText(goMod))
    val required = rt.version
    if (required == null || rt.replaced) return true
    val mismatch = compareRt(required, compiler) ?: return true
    if (goWorkHasRt(root, gowork)) return true
    note(if (mismatch.older) mismatch.message else "warning: " + mismatch.message)
    return !mismatch.older
}

/** True when a `.go` file below `gen/` of the project in [root] imports `rt`. */
private fun genImportsRt(root: String): Boolean =
    regularFilesBelow(join(root, "gen")) { false }.any { it.endsWith(".go") && readText(it).contains("\"" + RT_MODULE) }

/**
 * P-670: `go mod tidy` before the first build removes the `require` of `rt` that `gokt init` wrote (nothing imports it yet), and the type check of the generated Go then cannot
 * import it. After the compile, when the generated Go imports `rt` and `go.mod` does not require it, this adds the `require` of the compiler's version [compiler], as `init`
 * writes it (a `replace` stays in force). Not where a `go.work` has `rt`. A failure is a warning.
 */
fun restoreRtRequire(root: String, compiler: String, gowork: String) {
    val goMod = join(root, "go.mod")
    if (!isRegularFile(goMod) || !isDirectory(join(root, "gen")) || readRtRequire(readText(goMod)).version != null) return
    if (!genImportsRt(root) || goWorkHasRt(root, gowork)) return
    val r = runGo(root, listOf("mod", "edit", "-require=$RT_MODULE@$compiler"))
    if (r.first == 0) note("go.mod now requires $RT_MODULE $compiler (the generated Go imports it)")
    else note("warning: go.mod does not require $RT_MODULE, which the generated Go imports, and it could not be added: run `go mod edit -require=$RT_MODULE@$compiler`")
}

/** True when the `go.work` that Go would read for [root] replaces `rt` or uses a checkout of it. */
private fun goWorkHasRt(root: String, gowork: String): Boolean {
    if (gowork == "off") return false
    var work = ""
    if (gowork.isNotEmpty() && gowork != "auto") {
        if (isAbs(gowork) && isRegularFile(gowork)) work = gowork
    } else {
        var d = root
        while (work.isEmpty()) {
            val f = join(d, "go.work")
            if (isRegularFile(f)) work = f
            val up = parentOf(d)
            if (up == d) break
            d = up
        }
    }
    if (work.isEmpty()) return false
    return try {
        val text = readText(work)
        val dir = parentOf(clean(work))
        readRtRequire(text).replaced || goWorkUseDirs(text).any { use ->
            val mod = join(resolveClean(dir, use), "go.mod")
            isRegularFile(mod) && readText(mod).lines().any { whiteFields(it.trim()) == listOf("module", RT_MODULE) }
        }
    } catch (e: GoError) {
        false
    }
}

/**
 * P-239 (GK-084), moved here by P-252a: the arguments of `go test` for `gokt test -- <args>`. A package pattern after `--` (`./gen/a/`, `example.com/app/...`) replaces the default
 * `./...`; without one `./...` comes first, where `go test` always reads it as a package (after an unknown flag or `-args` it would be an argument of the test binary).
 *
 * What a package is follows `go test` itself (`cmd/go/internal/test/testflag.go`): the non-flag arguments before the first flag that `go test` does not know, and only one run
 * of them; a flag of `go test` or of the build that takes a value (`-run X`, `-count 1`, `-tags a,b`, `-timeout 1m`, `-o out`) takes the next argument as that value
 * unless it is written `-name=value`; `--`, `-args` and everything after them go to the test binary. A flag `go test` does not know (one of the test program's own) ends the
 * package list, and the argument after it, when it has no `=value`, may be its value. cli/.../GoTestArgs.kt is the JVM's copy for its command line until P-252c.
 */

/** The flags of `go test` and of the Go build that take a value, without the leading `-` (`test.<name>` is the same flag for the ones forwarded to the test binary). */
val GO_TEST_VALUE_FLAGS = setOf(
    // build flags (cmd/go/internal/work.AddBuildFlags, base.AddModFlag / AddModCommonFlags / AddChdirFlag)
    "C", "p", "asmflags", "compiler", "buildmode", "gcflags", "gccgoflags", "mod", "modfile", "overlay", "installsuffix", "ldflags", "pgo", "pkgdir", "tags", "toolexec",
    "debug-actiongraph", "debug-runtime-trace", "debug-trace",
    // go test itself
    "o", "covermode", "coverpkg", "coverprofile", "exec", "vet",
    // forwarded to the test binary
    "bench", "benchtime", "blockprofile", "blockprofilerate", "count", "cpu", "cpuprofile", "fuzz", "fuzzminimizetime", "fuzztime", "list", "memprofile", "memprofilerate",
    "mutexprofile", "mutexprofilefraction", "outputdir", "parallel", "run", "shuffle", "skip", "timeout", "trace",
)

/** The flags of `go test` and of the Go build without a value (`-race`, `-v`, `-short`, ...). */
val GO_TEST_BOOL_FLAGS = setOf(
    "n", "x", "a", "asan", "buildvcs", "json", "linkshared", "msan", "race", "trimpath", "work", "modcacherw",
    "c", "cover",
    "artifacts", "benchmem", "failfast", "fullpath", "short", "v",
)

/** The flags forwarded to the test binary, which `go test` also knows as `-test.<name>`. */
val GO_TEST_BINARY_FLAGS = setOf(
    "artifacts", "bench", "benchmem", "benchtime", "blockprofile", "blockprofilerate", "count", "coverprofile", "cpu", "cpuprofile", "failfast", "fullpath", "fuzz",
    "fuzzminimizetime", "fuzztime", "list", "memprofile", "memprofilerate", "mutexprofile", "mutexprofilefraction", "outputdir", "parallel", "run", "short", "shuffle",
    "skip", "timeout", "trace", "v",
)

/** The package patterns that `go test` reads in [args] (the arguments after `gokt test --`), in their order. */
fun goTestPackages(args: List<String>): List<String> {
    val packages = ArrayList<String>()
    var listClosed = false // go test's packageNames != nil: a package list was seen and ended, or an unknown flag came
    var inList = false
    var afterUnknownWithoutValue = false
    var i = 0
    while (i < args.size) {
        val a = args[i++]
        val wasAfterUnknown = afterUnknownWithoutValue
        afterUnknownWithoutValue = false
        if (a == "--") break
        if (a.length >= 2 && a[0] == '-') {
            inList = false
            val name = a.trimStart('-').substringBefore("=")
            val inline = a.contains("=")
            val bare = name.removePrefix("test.")
            val known: String? = if (name == bare || bare in GO_TEST_BINARY_FLAGS) bare else null
            if (known != null && known in GO_TEST_VALUE_FLAGS) {
                if (!inline) i++ // the next argument is the value, whatever it looks like
            } else if (known != null && known in GO_TEST_BOOL_FLAGS) {
                // no value
            } else {
                if (a == "-args" || a == "--args") break
                listClosed = true
                afterUnknownWithoutValue = !inline
            }
            if (packages.isNotEmpty()) listClosed = true
            continue
        }
        if (listClosed && !inList) {
            if (wasAfterUnknown) continue // the value of the unknown flag before it
            break // an argument of the test binary, and so is everything after it
        }
        packages.add(a)
        inList = true
    }
    return packages
}

/** The arguments after `go test [-tags ...]`: [args] as they are when they name a package, else `./...` and then [args]. */
fun goTestCommandArgs(args: List<String>): List<String> = if (goTestPackages(args).isNotEmpty()) args else listOf("./...") + args

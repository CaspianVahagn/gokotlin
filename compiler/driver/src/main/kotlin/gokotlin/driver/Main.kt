package gokotlin.driver

import java.nio.file.Path
import kotlin.system.exitProcess

private const val USAGE = "usage: gokotlin-driver irDump [--all] [--phases=N] <files.kt…> | compile <files.kt…> -o <outDir> [--line-paths=relative|absolute]"

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "irDump" -> {
            val rest = args.drop(1)
            val files = rest.filter { !it.startsWith("--") }.map { Path.of(it) }
            if (files.isEmpty()) {
                System.err.println("usage: irDump [--all] [--phases=N] <files.kt…>")
                exitProcess(2)
            }
            exitProcess(irDump(files, "--all" in rest, Path.of("").toAbsolutePath(), System.out, System.err, rest.firstOrNull { it.startsWith("--phases=") }?.substringAfter('=')?.toInt() ?: 0))
        }
        "compile" -> {
            val rest = args.drop(1)
            val o = rest.indexOf("-o")
            if (o < 0 || o + 1 >= rest.size) {
                System.err.println("usage: compile <files.kt…> -o <outDir>")
                exitProcess(2)
            }
            val outDir = Path.of(rest[o + 1])
            val lp = rest.firstOrNull { it.startsWith("--line-paths=") }?.substringAfter('=')
            val linePaths = when (lp) {
                null, "relative" -> LinePaths.RELATIVE
                "absolute" -> LinePaths.ABSOLUTE
                else -> { System.err.println("--line-paths expects relative|absolute"); exitProcess(2) }
            }
            val files = (rest.take(o) + rest.drop(o + 2)).filter { !it.startsWith("--line-paths=") }.map { Path.of(it) }
            if (files.isEmpty()) {
                System.err.println("usage: compile <files.kt…> -o <outDir>")
                exitProcess(2)
            }
            val result = Driver.compile(files, outDir, Path.of("").toAbsolutePath(), linePaths)
            result.diagnostics.forEach { System.err.println(it) }
            result.internalError?.let { System.err.println(it) }
            exitProcess(result.exitCode)
        }
        else -> {
            System.err.println(USAGE)
            exitProcess(2)
        }
    }
}

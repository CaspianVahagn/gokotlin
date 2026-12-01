package gokotlin.driver

import java.nio.file.Path
import kotlin.system.exitProcess

private const val USAGE = "usage: gokotlin-driver irDump [--all] <files.kt…> | compile <files.kt…> -o <outDir>"

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "irDump" -> {
            val rest = args.drop(1)
            val files = rest.filter { !it.startsWith("--") }.map { Path.of(it) }
            if (files.isEmpty()) {
                System.err.println("usage: irDump [--all] <files.kt…>")
                exitProcess(2)
            }
            exitProcess(irDump(files, "--all" in rest, Path.of("").toAbsolutePath(), System.out, System.err))
        }
        "compile" -> {
            val rest = args.drop(1)
            val o = rest.indexOf("-o")
            if (o < 0 || o + 1 >= rest.size) {
                System.err.println("usage: compile <files.kt…> -o <outDir>")
                exitProcess(2)
            }
            val outDir = Path.of(rest[o + 1])
            val files = (rest.take(o) + rest.drop(o + 2)).map { Path.of(it) }
            if (files.isEmpty()) {
                System.err.println("usage: compile <files.kt…> -o <outDir>")
                exitProcess(2)
            }
            val result = Driver.compile(files, outDir, Path.of("").toAbsolutePath())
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

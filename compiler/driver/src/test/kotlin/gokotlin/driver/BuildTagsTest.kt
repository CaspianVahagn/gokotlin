package gokotlin.driver

import gokotlin.goast.BuildConstraint
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BuildTagsTest {
    private fun p(n: String) = Path.of(n)

    @Test
    fun complementaryFilesAreNeverInOneSelection() {
        val files = listOf("Main.kt", "Cgo.kt", "Pure.kt", "Win.kt", "Nix.kt").map(::p)
        val c = mapOf(p("Cgo.kt") to BuildConstraint.parse("cgo"), p("Pure.kt") to BuildConstraint.parse("!cgo"), p("Win.kt") to BuildConstraint.parse("windows"), p("Nix.kt") to BuildConstraint.parse("!windows"))
        val sels = BuildTags.selections(files, c)!!
        assertEquals(setOf(listOf("Main.kt", "Cgo.kt", "Win.kt"), listOf("Main.kt", "Cgo.kt", "Nix.kt"), listOf("Main.kt", "Pure.kt", "Win.kt"), listOf("Main.kt", "Pure.kt", "Nix.kt")), sels.map { s -> s.map { it.toString() } }.toSet())
    }

    @Test
    fun onlyOneOsHoldsAtATime() {
        val files = listOf("L.kt", "W.kt").map(::p)
        val c = mapOf(p("L.kt") to BuildConstraint.parse("linux"), p("W.kt") to BuildConstraint.parse("windows"))
        val sels = BuildTags.selections(files, c)!!.map { s -> s.map { it.toString() } }
        assertEquals(setOf(listOf("L.kt"), listOf("W.kt"), emptyList()), sels.toSet())
    }

    @Test
    fun tooManyTagsAreRefused() {
        val files = (0 until 10).map { p("f$it.kt") }
        assertEquals(null, BuildTags.selections(files, files.mapIndexed { i, f -> f to BuildConstraint.parse("tag$i") }.toMap()))
    }

    @Test
    fun readFindsTheAnnotationAndReportsAMalformedOne(@TempDir dir: Path) {
        val ok = dir.resolve("Ok.kt").also { java.nio.file.Files.writeString(it, "@file:GoBuild(\"cgo\")\n\nfun f() {}\n") }
        val bad = dir.resolve("Bad.kt").also { java.nio.file.Files.writeString(it, "\n@file:GoBuild(\"cgo ||\")\n") }
        val r = BuildTags.read(listOf(ok, bad), dir)
        assertEquals(listOf(ok), r.constraints.keys.toList())
        assertEquals(1, r.problems.size)
        assertEquals(true, r.problems[0].startsWith("Bad.kt:2:1: error: @GoBuild(\"cgo ||\")"), r.problems[0])
    }
}

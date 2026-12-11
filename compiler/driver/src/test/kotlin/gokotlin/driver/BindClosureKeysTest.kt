package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-183 (GK-042): the closure keys of [GoBindings.closureKeys] with the real `go list` (offline: local replaces only). The key of a package must change with
 * everything its bind JSON depends on and with nothing that differs between the projects of a workspace.
 */
class BindClosureKeysTest {
    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    private val env = System.getenv().filterKeys { it != "GOFLAGS" && it != "GOWORK" } + mapOf("GOPROXY" to "off")

    /** A module `example.com/dep` (packages x -> y, z on its own, a nested module), `example.com/other`, and two consumers at different depths. */
    private fun fixture(tmp: Path) {
        write(tmp.resolve("dep/go.mod"), "module example.com/dep\n\ngo 1.26\n")
        write(tmp.resolve("dep/x/x.go"), "package x\n\nimport \"example.com/dep/y\"\n\nfunc F() y.T { return 0 }\n")
        write(tmp.resolve("dep/y/y.go"), "package y\n\ntype T int\n")
        write(tmp.resolve("dep/z/z.go"), "package z\n\nfunc Z() {}\n")
        write(tmp.resolve("dep/nested/go.mod"), "module example.com/dep/nested\n\ngo 1.26\n")
        write(tmp.resolve("dep/nested/n.go"), "package nested\n")
        write(tmp.resolve("other/go.mod"), "module example.com/other\n\ngo 1.26\n")
        write(tmp.resolve("other/o/o.go"), "package o\n\nimport \"strings\"\n\nfunc O() string { return strings.ToUpper(\"o\") }\n")
        write(tmp.resolve("a/go.mod"), "module example.com/a\n\ngo 1.26\n\nrequire (\n\texample.com/dep v0.0.0\n\texample.com/other v0.0.0\n)\n\nreplace example.com/dep => ../dep\n\nreplace example.com/other => ../other\n")
        write(tmp.resolve("a/own/own.go"), "package own\n\nimport \"example.com/dep/x\"\n\nvar V = x.F()\n")
        // another module line, another go line, a replace written as another relative path, no requirement of example.com/other
        write(tmp.resolve("ws/b/go.mod"), "module example.com/b\n\ngo 1.26.0\n\nrequire example.com/dep v0.0.0\n\nreplace example.com/dep => ../../dep\n")
    }

    private fun bindings(module: Path, env: Map<String, String> = this.env) = GoBindings(Path.of("unused"), module.resolve("build/gokt"), module, env = env)

    @Test
    fun `the projects of a workspace get the same key for the same closure, whatever their go_mod says`(@TempDir tmp: Path) {
        fixture(tmp)
        val a = bindings(tmp.resolve("a")).closureKeys(listOf("example.com/dep/x", "strings", "example.com/other/o"))
        val b = bindings(tmp.resolve("ws/b")).closureKeys(listOf("example.com/dep/x", "strings"))
        assertEquals(setOf("example.com/dep/x", "strings", "example.com/other/o"), a.keys, a.toString())
        assertEquals(a["example.com/dep/x"], b["example.com/dep/x"])
        assertEquals(a["strings"], b["strings"])
        assertEquals(a, bindings(tmp.resolve("a")).closureKeys(listOf("example.com/other/o", "strings", "example.com/dep/x")), "the same in every run, whatever the order")
    }

    @Test
    fun `a change in a module of the closure changes the key, a change elsewhere does not`(@TempDir tmp: Path) {
        fixture(tmp)
        val packages = listOf("example.com/dep/x", "example.com/other/o", "strings")
        fun keys() = bindings(tmp.resolve("a")).closureKeys(packages)
        val before = keys()

        write(tmp.resolve("other/o/o.go"), "package o\n\nfunc O() int { return 1 }\n")
        val other = keys()
        assertEquals(before["example.com/dep/x"], other["example.com/dep/x"], "example.com/other is not in the closure of x")
        assertNotEquals(before["example.com/other/o"], other["example.com/other/o"], "an edit of the replaced module of o")
        assertEquals(before["strings"], other["strings"])

        write(tmp.resolve("dep/nested/n.go"), "package nested\n\nfunc N() {}\n")
        assertEquals(other["example.com/dep/x"], keys()["example.com/dep/x"], "a nested module is not part of example.com/dep")

        write(tmp.resolve("dep/y/y.go"), "package y\n\ntype T string\n")
        val dep = keys()
        assertNotEquals(other["example.com/dep/x"], dep["example.com/dep/x"], "an edit of a package that x imports")
        write(tmp.resolve("dep/z/extra.go"), "package z\n")
        assertNotEquals(dep["example.com/dep/x"], keys()["example.com/dep/x"], "a new file of the module (its content is the module at this version)")
    }

    @Test
    fun `another version or replacement of a module of the closure is another key`(@TempDir tmp: Path) {
        fixture(tmp)
        val first = bindings(tmp.resolve("a")).closureKeys(listOf("example.com/dep/x"))
        // the same files at another place, replaced from there: the same key
        tmp.resolve("dep").toFile().copyRecursively(tmp.resolve("copy/dep").toFile())
        val goMod = tmp.resolve("a/go.mod")
        Files.writeString(goMod, Files.readString(goMod).replace("=> ../dep", "=> ../copy/dep"))
        assertEquals(first, bindings(tmp.resolve("a")).closureKeys(listOf("example.com/dep/x")))
        // another required version of the replaced module: another key
        Files.writeString(goMod, Files.readString(goMod).replace("example.com/dep v0.0.0", "example.com/dep v0.1.0").replace("replace example.com/dep =>", "replace example.com/dep v0.1.0 =>"))
        val other = bindings(tmp.resolve("a")).closureKeys(listOf("example.com/dep/x"))
        assertEquals(setOf("example.com/dep/x"), other.keys, other.toString())
        assertNotEquals(first, other)
    }

    @Test
    fun `packages of the main module, packages with errors, a vendor directory and other GOFLAGS get no closure key`(@TempDir tmp: Path) {
        fixture(tmp)
        val a = tmp.resolve("a")
        val keys = bindings(a).closureKeys(listOf("example.com/a/own", "example.com/missing/p", "example.com/dep/x"))
        assertEquals(setOf("example.com/dep/x"), keys.keys, "the main module's package and a package no module provides are keyed by go.mod")
        assertFalse(Files.readString(a.resolve("go.mod")).contains("missing"), "the listing does not touch go.mod")
        assertFalse(Files.exists(a.resolve("go.sum")), "nor go.sum")
        assertFalse(Files.list(a.resolve("build/gokt")).use { it.toList() }.any { it.fileName.toString().startsWith("closure-") }, "its copy is removed")

        for (flags in listOf("-mod=vendor", "-modfile=other.mod", "-mod=mod -tags=x")) {
            assertTrue(bindings(a, env + mapOf("GOFLAGS" to flags)).closureKeys(listOf("example.com/dep/x")).isEmpty(), flags)
        }
        assertEquals(keys["example.com/dep/x"], bindings(a, env + mapOf("GOFLAGS" to "-mod=mod")).closureKeys(listOf("example.com/dep/x"))["example.com/dep/x"])
        Files.createDirectories(a.resolve("vendor"))
        assertTrue(bindings(a).closureKeys(listOf("example.com/dep/x")).isEmpty(), "a vendor directory")
    }

    @Test
    fun `a project without the go_sum lines of a required module gets the key of one that has them, and its go_sum stays as it is`(@TempDir tmp: Path) {
        // a file:// Go proxy with example.com/remote v1.0.0 (package r), an own module cache, no checksum database
        val v = Files.createDirectories(tmp.resolve("proxy/example.com/remote/@v"))
        val goMod = "module example.com/remote\n\ngo 1.26\n"
        Files.writeString(v.resolve("list"), "v1.0.0\n")
        Files.writeString(v.resolve("v1.0.0.info"), "{\"Version\":\"v1.0.0\",\"Time\":\"2024-01-01T00:00:00Z\"}")
        Files.writeString(v.resolve("v1.0.0.mod"), goMod)
        java.util.zip.ZipOutputStream(Files.newOutputStream(v.resolve("v1.0.0.zip"))).use { zip ->
            for ((name, text) in listOf("go.mod" to goMod, "r/r.go" to "package r\n\nfunc R() int { return 1 }\n")) {
                zip.putNextEntry(java.util.zip.ZipEntry("example.com/remote@v1.0.0/$name")); zip.write(text.toByteArray()); zip.closeEntry()
            }
        }
        val proxyEnv = env + mapOf("GOPROXY" to tmp.resolve("proxy").toUri().toString().trimEnd('/'), "GOMODCACHE" to tmp.resolve("modcache").toString(), "GOSUMDB" to "off", "GOFLAGS" to "-mod=mod")
        val require = "\nrequire example.com/remote v1.0.0\n"
        val first = write(tmp.resolve("first/go.mod"), "module example.com/first\n\ngo 1.26\n$require").parent
        val second = write(tmp.resolve("second/go.mod"), "module example.com/second\n\ngo 1.26\n$require").parent
        // the first project has its go.sum complete (as after its first bind), the second has none (its first build)
        assertEquals(0, ProcessBuilder("go", "mod", "download", "example.com/remote").directory(first.toFile()).also { it.environment().putAll(proxyEnv); it.environment()["GOWORK"] = "off" }.inheritIO().start().waitFor())
        assertTrue(Files.readString(first.resolve("go.sum")).contains("example.com/remote v1.0.0 h1:"))
        val complete = bindings(first, proxyEnv).closureKeys(listOf("example.com/remote/r"))
        val fresh = bindings(second, proxyEnv).closureKeys(listOf("example.com/remote/r"))
        assertEquals(setOf("example.com/remote/r"), fresh.keys, fresh.toString())
        assertEquals(complete, fresh)
        assertFalse(Files.exists(second.resolve("go.sum")), "the listing writes the go.sum lines into its copy only")
        assertEquals("module example.com/second\n\ngo 1.26\n$require", Files.readString(second.resolve("go.mod")))
    }

    @Test
    fun `a package of a replaced module that is a symbolic link is part of the key`(@TempDir tmp: Path) {
        fixture(tmp)
        // dep/y is a link to a directory outside the module: Go reads the package through it
        val outside = write(tmp.resolve("outside/y.go"), "package y\n\ntype T int\n").parent
        tmp.resolve("dep/y").toFile().deleteRecursively()
        Files.createSymbolicLink(tmp.resolve("dep/y"), outside)
        val before = bindings(tmp.resolve("a")).closureKeys(listOf("example.com/dep/x"))
        assertEquals(setOf("example.com/dep/x"), before.keys, before.toString())
        write(outside.resolve("y.go"), "package y\n\ntype T string\n")
        assertNotEquals(before, bindings(tmp.resolve("a")).closureKeys(listOf("example.com/dep/x")))
    }
}

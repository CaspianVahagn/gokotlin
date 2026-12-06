package gokotlin.intellij

import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.module.Module
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.testFramework.HeavyPlatformTestCase

/**
 * S8-13: the SDK of the IDE-analysis modules is cleared (the module is then analysed without a JDK), other modules keep theirs.
 * Not covered: that K2 really maps no `java.lang.String` without the SDK; the light fixture cannot reproduce `-Xstdlib-compilation`
 * (the compiler arguments are not settable through public API), so that part is the manual check in docs/ide.md.
 */
class GoktModuleSdkTest : HeavyPlatformTestCase() {
    private fun newModule(name: String): Module = createModule(name)

    private var sdkCreated = false
    private val sdk by lazy { sdkCreated = true; com.intellij.openapi.projectRoots.impl.SdkConfigurationUtil.createAndAddSDK(System.getProperty("java.home"), com.intellij.openapi.projectRoots.JavaSdk.getInstance()) ?: error("no SDK") }

    override fun tearDown() {
        try {
            if (sdkCreated) runWriteAction { com.intellij.openapi.projectRoots.ProjectJdkTable.getInstance().removeJdk(sdk) }
        } finally {
            super.tearDown()
        }
    }

    private fun withSdk(m: Module) {
        val sdk = sdk
        ModuleRootModificationUtil.setModuleSdk(m, sdk)
    }

    private fun noSdk(m: Module) = ModuleRootManager.getInstance(m).let { it.sdk == null && !it.isSdkInherited }

    fun testIdeAndStdlibModulesLoseTheSdk() {
        val ide = newModule("gokotlin.ide-e2e-io_writer.main")
        val ideRoot = newModule("gokotlin.ide-golden-args")
        val stdlib = newModule("gokotlin.stdlib.main")
        listOf(ide, ideRoot, stdlib).forEach(::withSdk)
        listOf(ide, ideRoot, stdlib).forEach { assertFalse(it.name, noSdk(it)) }
        assertEquals(3, GoktModuleSdk.clear(project).size)
        listOf(ide, ideRoot, stdlib).forEach { assertTrue(it.name, noSdk(it)) }
        assertTrue("idempotent", GoktModuleSdk.clear(project).isEmpty())
    }

    fun testInheritedSdkIsCleared() {
        val ide = newModule("gokotlin.ide-e2e-json.main")
        ModuleRootModificationUtil.updateModel(ide) { it.inheritSdk() }
        assertTrue(ModuleRootManager.getInstance(ide).isSdkInherited)
        GoktModuleSdk.clear(project)
        assertTrue(noSdk(ide))
    }

    fun testOtherModulesKeepTheSdk() {
        val ide = newModule("gokotlin.ide-e2e-json.main")
        val app = newModule("gokotlin.app.main")
        listOf(ide, app).forEach(::withSdk)
        GoktModuleSdk.clear(project)
        assertTrue(noSdk(ide))
        assertFalse("plain module", noSdk(app))
    }

    /** P-97: a source-set module `<root>.main` whose content root is `<p>/src/main`, `<p>` holding [files] (relative paths; ending `/` = dir). */
    private fun projectModule(name: String, vararg files: String): Module {
        val dir = createTempDirectory().toPath()
        files.forEach { f ->
            val p = dir.resolve(f.trimEnd('/'))
            if (f.endsWith("/")) java.nio.file.Files.createDirectories(p)
            else { java.nio.file.Files.createDirectories(p.parent); java.nio.file.Files.writeString(p, "") }
        }
        java.nio.file.Files.createDirectories(dir.resolve("src/main"))
        val m = newModule(name)
        ModuleRootModificationUtil.addContentRoot(m, dir.resolve("src/main").toString())
        withSdk(m)
        return m
    }

    fun testUserProjectWithGoktYamlLosesTheSdk() {
        val main = projectModule("playground.main", "gokt.yaml", "go.mod")
        val test = projectModule("other.test", "gokt.yaml")
        assertEquals(setOf(main, test), GoktModuleSdk.clear(project).toSet())
        assertTrue(noSdk(main))
        assertTrue(noSdk(test))
        assertTrue("idempotent", GoktModuleSdk.clear(project).isEmpty())
    }

    fun testUserProjectWithGoModAndKotlinSourcesLosesTheSdk() {
        val main = projectModule("legacy.main", "go.mod", "src/main/kotlin/")
        GoktModuleSdk.clear(project)
        assertTrue(noSdk(main))
    }

    fun testJvmAndGoOnlyModulesKeepTheSdk() {
        val jvm = projectModule("app.main", "build.gradle.kts", "src/main/kotlin/")
        val goOnly = projectModule("rt.main", "go.mod")
        GoktModuleSdk.clear(project)
        assertFalse("plain JVM module", noSdk(jvm))
        assertFalse("Go module without Kotlin sources", noSdk(goOnly))
    }

    fun testStdlibWithoutIdeModulesIsNotTouched() {
        val stdlib = newModule("lib.stdlib.main")
        val m = ModuleManager.getInstance(project).modules.filter { it.name.split('.').any { p -> p.startsWith("ide-") } }
        assertTrue(m.isEmpty())
        withSdk(stdlib)
        GoktModuleSdk.clear(project)
        assertFalse(noSdk(stdlib))
    }
}

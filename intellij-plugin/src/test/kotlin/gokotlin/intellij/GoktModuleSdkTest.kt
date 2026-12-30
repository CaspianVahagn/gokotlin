package gokotlin.intellij

import com.intellij.codeInsight.daemon.ProjectSdkSetupValidator
import com.intellij.ide.JavaUiBundle
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.projectRoots.JavaSdk
import com.intellij.openapi.projectRoots.JavaSdkType
import com.intellij.openapi.projectRoots.ProjectJdkTable
import com.intellij.openapi.projectRoots.Sdk
import com.intellij.openapi.projectRoots.impl.SdkConfigurationUtil
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.OrderRootType
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiManager
import com.intellij.testFramework.HeavyPlatformTestCase
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.PsiTestUtil
import com.intellij.ui.EditorNotificationPanel
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.permissions.KaAllowAnalysisOnEdt
import org.jetbrains.kotlin.analysis.api.permissions.allowAnalysisOnEdt
import org.jetbrains.kotlin.idea.configuration.KotlinSetupEnvironmentNotificationProvider
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtFile
import java.nio.file.Files
import java.nio.file.Path

/**
 * S8-13 / P-223: the IDE-analysis modules and gokotlin project modules get the empty gokotlin SDK ([GoktSdkType]: no roots, so no JDK class),
 * other modules keep theirs; the Kotlin plugin's "Project JDK is not defined / Setup SDK" banner, shown for `sdk == null`, goes away.
 * Not covered: that K2 really maps no `java.lang.String` onto `kotlin.String` under `-Xstdlib-compilation` (the compiler arguments are not
 * settable through public API in the fixture); covered is that no `java.lang` class is reachable from such a module. The GUI part is the
 * manual check in docs/ide.md.
 */
class GoktModuleSdkTest : HeavyPlatformTestCase() {
    private fun newModule(name: String): Module = createModule(name)

    private var jdkCreated = false
    private val jdk: Sdk by lazy { jdkCreated = true; SdkConfigurationUtil.createAndAddSDK(System.getProperty("java.home"), JavaSdk.getInstance()) ?: error("no SDK") }

    private val table get() = ProjectJdkTable.getInstance()
    private fun goktSdks(): List<Sdk> = table.getSdksOfType(GoktSdkType.getInstance())

    override fun tearDown() {
        try {
            runWriteAction {
                if (jdkCreated) table.removeJdk(jdk)
                // the gokotlin SDKs the tests created; a leaked SDK fails the platform test framework
                goktSdks().forEach { table.removeJdk(it) }
                extraSdks.forEach { table.removeJdk(it) }
            }
        } finally {
            super.tearDown()
        }
    }

    private val extraSdks = mutableListOf<Sdk>()

    private fun withJdk(m: Module) = ModuleRootModificationUtil.setModuleSdk(m, jdk)
    private fun withNullSdk(m: Module) = ModuleRootModificationUtil.updateModel(m) { it.sdk = null }

    private fun hasGoktSdk(m: Module) = ModuleRootManager.getInstance(m).let { !it.isSdkInherited && it.sdk?.sdkType is GoktSdkType }
    private fun hasJdk(m: Module) = ModuleRootManager.getInstance(m).let { !it.isSdkInherited && it.sdk == jdk }

    fun testIdeAndStdlibModulesGetTheGoktSdk() {
        val ide = newModule("gokotlin.ide-e2e-io_writer.main")
        val ideRoot = newModule("gokotlin.ide-golden-args")
        val stdlib = newModule("gokotlin.stdlib.main")
        listOf(ide, ideRoot, stdlib).forEach(::withJdk)
        listOf(ide, ideRoot, stdlib).forEach { assertFalse(it.name, hasGoktSdk(it)) }
        assertEquals(3, GoktModuleSdk.apply(project).size)
        listOf(ide, ideRoot, stdlib).forEach { assertTrue(it.name, hasGoktSdk(it)) }
        assertTrue("idempotent", GoktModuleSdk.apply(project).isEmpty())
    }

    fun testInheritedSdkIsReplaced() {
        val ide = newModule("gokotlin.ide-e2e-json.main")
        ModuleRootModificationUtil.updateModel(ide) { it.inheritSdk() }
        assertTrue(ModuleRootManager.getInstance(ide).isSdkInherited)
        GoktModuleSdk.apply(project)
        assertTrue(hasGoktSdk(ide))
    }

    /** A module that an older plugin version left with no SDK (`<No SDK>`) is migrated. */
    fun testNullSdkIsMigrated() {
        val ide = newModule("gokotlin.ide-e2e-json.main")
        withNullSdk(ide)
        ModuleRootManager.getInstance(ide).let { assertTrue(it.sdk == null && !it.isSdkInherited) }
        assertEquals(listOf(ide), GoktModuleSdk.apply(project))
        assertTrue(hasGoktSdk(ide))
        assertTrue("idempotent", GoktModuleSdk.apply(project).isEmpty())
    }

    fun testOtherModulesKeepTheSdk() {
        val ide = newModule("gokotlin.ide-e2e-json.main")
        val app = newModule("gokotlin.app.main")
        val inheriting = newModule("gokotlin.compiler.backend.main")
        listOf(ide, app).forEach(::withJdk)
        ModuleRootModificationUtil.updateModel(inheriting) { it.inheritSdk() }
        GoktModuleSdk.apply(project)
        assertTrue(hasGoktSdk(ide))
        assertTrue("plain JVM module keeps its JDK", hasJdk(app))
        assertTrue("an inheriting JVM module still inherits", ModuleRootManager.getInstance(inheriting).isSdkInherited)
        assertFalse("the project SDK is not touched", GoktSdk.isGoktSdk(com.intellij.openapi.roots.ProjectRootManager.getInstance(project).projectSdk))
    }

    /** One gokotlin SDK in the table after several runs, new modules and a second open project; all modules share it. */
    fun testExactlyOneGoktSdk() {
        assertEmpty(goktSdks())
        val a = newModule("gokotlin.ide-golden-a")
        withJdk(a)
        GoktModuleSdk.apply(project)
        val b = newModule("gokotlin.ide-golden-b")
        withNullSdk(b)
        assertEquals(listOf(b), GoktModuleSdk.apply(project))
        assertTrue(GoktModuleSdk.apply(project).isEmpty())
        assertEquals(1, goktSdks().size)
        val sdk = goktSdks().single()
        assertEquals(GoktSdk.NAME, sdk.name)
        assertSame(sdk, ModuleRootManager.getInstance(a).sdk)
        assertSame(sdk, ModuleRootManager.getInstance(b).sdk)

        val dir = createTempDirectory().toPath()
        val other = PlatformTestUtil.loadAndOpenProject(dir, testRootDisposable)
        val c = doCreateRealModuleIn("other.ide-golden-c", other, moduleType)
        ModuleRootModificationUtil.setModuleSdk(c, jdk)
        assertEquals(listOf(c), GoktModuleSdk.apply(other))
        assertEquals("no duplicate for a second project", 1, goktSdks().size)
        assertSame(sdk, ModuleRootManager.getInstance(c).sdk)
    }

    /** A JDK the user named `gokotlin` is neither reused nor renamed; ours gets a unique name. A renamed gokotlin SDK is reused. */
    fun testSdkNamedGokotlinOfAnotherType() {
        val userJdk = SdkConfigurationUtil.createAndAddSDK(System.getProperty("java.home"), JavaSdk.getInstance()) ?: error("no SDK")
        extraSdks += userJdk
        runWriteAction { userJdk.sdkModificator.apply { name = GoktSdk.NAME }.commitChanges() }
        val ide = newModule("gokotlin.ide-golden-a")
        withJdk(ide)
        GoktModuleSdk.apply(project)
        assertTrue(hasGoktSdk(ide))
        val ours = ModuleRootManager.getInstance(ide).sdk!!
        assertNotSame(userJdk, ours)
        assertFalse(GoktSdk.NAME == ours.name)
        assertEquals(GoktSdk.NAME, userJdk.name)

        runWriteAction { ours.sdkModificator.apply { name = "my gokotlin" }.commitChanges() }
        val ide2 = newModule("gokotlin.ide-golden-b")
        withJdk(ide2)
        GoktModuleSdk.apply(project)
        assertEquals(1, goktSdks().size)
        assertSame(ours, ModuleRootManager.getInstance(ide2).sdk)
    }

    /** P-850: the SDK `gokotlin` that a plugin up to 0.22.2 made is renamed and reused; no second one, and a module that has it keeps it. */
    fun testSdkOfAnOlderPluginIsRenamedNotDoubled() {
        val old = runWriteAction { table.createSdk(GoktSdk.OLD_NAME, GoktSdkType.getInstance()).also { table.addJdk(it) } }
        val had = newModule("gokotlin.ide-golden-a")
        ModuleRootModificationUtil.setModuleSdk(had, old)
        val needs = newModule("gokotlin.ide-golden-b")
        withJdk(needs)
        GoktModuleSdk.apply(project)
        assertEquals(1, goktSdks().size)
        assertEquals("gokt", goktSdks().single().name)
        for (m in listOf(had, needs)) assertSame(m.name, goktSdks().single(), ModuleRootManager.getInstance(m).sdk)
    }

    /** The SDK can carry nothing: no roots, no home, not a JDK, and the SDK editor cannot add class roots. */
    fun testGoktSdkIsEmpty() {
        val ide = newModule("gokotlin.ide-golden-a")
        withJdk(ide)
        GoktModuleSdk.apply(project)
        val sdk = ModuleRootManager.getInstance(ide).sdk!!
        val type = sdk.sdkType as GoktSdkType
        assertFalse("not a JavaSdkType", JavaSdkType::class.java.isInstance(sdk.sdkType))
        for (root in OrderRootType.getAllTypes()) assertEquals(root.name(), 0, sdk.rootProvider.getUrls(root).size)
        assertFalse(type.isRootTypeApplicable(OrderRootType.CLASSES))
        assertTrue("no home: ${sdk.homePath}", sdk.homePath.isNullOrEmpty())
        assertTrue("not shown as invalid in Project Structure", type.sdkHasValidPath(sdk))
        assertFalse(type.allowCreationByUser())
        assertEquals(GoktSdk.version(), sdk.versionString)
        assertEquals(0, ModuleRootManager.getInstance(ide).orderEntries().sdkOnly().classes().urls.size)
    }

    /** The stored version string follows the plugin after an update, at the next run that changes a module (no write of its own). */
    fun testVersionStringFollowsThePlugin() {
        val a = newModule("gokotlin.ide-golden-a")
        withJdk(a)
        GoktModuleSdk.apply(project)
        val sdk = goktSdks().single()
        runWriteAction { sdk.sdkModificator.apply { versionString = "0.0.1-old" }.commitChanges() }
        assertTrue(GoktModuleSdk.apply(project).isEmpty())
        assertEquals("no module changed: nothing written", "0.0.1-old", sdk.versionString)
        withJdk(a)
        GoktModuleSdk.apply(project)
        assertEquals(GoktSdk.version(), goktSdks().single().versionString)
    }

    /** No `java.lang` class is reachable from a module with the gokotlin SDK; with the JDK it is (the control). */
    fun testNoJavaLangClassReachesTheModule() {
        val withGokt = newModule("gokotlin.ide-golden-a")
        val withJdk = newModule("gokotlin.app.main")
        withJdk(withGokt)
        withJdk(withJdk)
        GoktModuleSdk.apply(project)
        IndexingTestUtil.waitUntilIndexesAreReady(project)
        val facade = JavaPsiFacade.getInstance(project)
        assertNotNull("control: the JDK module sees java.lang.String", facade.findClass("java.lang.String", withJdk.getModuleWithDependenciesAndLibrariesScope(false)))
        assertNull(facade.findClass("java.lang.String", withGokt.getModuleWithDependenciesAndLibrariesScope(false)))
        assertNull(facade.findClass("java.util.Collection", withGokt.getModuleWithDependenciesAndLibrariesScope(false)))
    }

    /** P-97: a source-set module `<root>.main` whose content root is `<p>/src/main`, `<p>` holding [files] (relative paths; ending `/` = dir). */
    private fun projectModule(name: String, vararg files: String): Module {
        val dir = createTempDirectory().toPath()
        files.forEach { f ->
            val p = dir.resolve(f.trimEnd('/'))
            if (f.endsWith("/")) Files.createDirectories(p)
            else { Files.createDirectories(p.parent); Files.writeString(p, "") }
        }
        Files.createDirectories(dir.resolve("src/main"))
        val m = newModule(name)
        ModuleRootModificationUtil.addContentRoot(m, dir.resolve("src/main").toString())
        withJdk(m)
        return m
    }

    fun testUserProjectWithGoktYamlGetsTheGoktSdk() {
        val main = projectModule("playground.main", "gokt.yaml", "go.mod")
        val test = projectModule("other.test", "gokt.yaml")
        assertEquals(setOf(main, test), GoktModuleSdk.apply(project).toSet())
        assertTrue(hasGoktSdk(main))
        assertTrue(hasGoktSdk(test))
        assertTrue("idempotent", GoktModuleSdk.apply(project).isEmpty())
    }

    fun testUserProjectWithGoModAndKotlinSourcesGetsTheGoktSdk() {
        val main = projectModule("legacy.main", "go.mod", "src/main/kotlin/")
        GoktModuleSdk.apply(project)
        assertTrue(hasGoktSdk(main))
    }

    fun testJvmAndGoOnlyModulesKeepTheSdk() {
        val jvm = projectModule("app.main", "build.gradle.kts", "src/main/kotlin/")
        val goOnly = projectModule("rt.main", "go.mod")
        GoktModuleSdk.apply(project)
        assertTrue("plain JVM module", hasJdk(jvm))
        assertTrue("Go module without Kotlin sources", hasJdk(goOnly))
    }

    fun testStdlibWithoutIdeModulesIsNotTouched() {
        val stdlib = newModule("lib.stdlib.main")
        val m = ModuleManager.getInstance(project).modules.filter { it.name.split('.').any { p -> p.startsWith("ide-") } }
        assertTrue(m.isEmpty())
        withJdk(stdlib)
        GoktModuleSdk.apply(project)
        assertTrue(hasJdk(stdlib))
    }

    // --- P-223: the Kotlin plugin's banner ---

    /** The text of the banner [KotlinSetupEnvironmentNotificationProvider] shows for [file], or null when it shows none. */
    private fun banner(file: VirtualFile): String? {
        val panel = KotlinSetupEnvironmentNotificationProvider().collectNotificationData(project, file) ?: return null
        val editor = TextEditorProvider.getInstance().createEditor(project, file)
        try {
            return (panel.apply(editor) as EditorNotificationPanel?)?.text
        } finally {
            Disposer.dispose(editor)
        }
    }

    /**
     * A `.kt` file in a source root of an `ide-*` module. A JPS module (the fixture has no Gradle import) gets the banner only with a
     * `kotlin-stdlib` library on disk (`kotlinStdlibExistsOnDiskForJPS`), so it gets one.
     */
    private fun kotlinFileIn(m: Module): VirtualFile {
        val dir = createTempDirectory().toPath()
        val src = dir.resolve("src/main/kotlin")
        Files.createDirectories(src)
        Files.writeString(src.resolve("Main.kt"), "fun main() {\n    println(\"\".isEmpty())\n}\n")
        val root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(dir)!!
        ModuleRootModificationUtil.addContentRoot(m, root)
        PsiTestUtil.addSourceRoot(m, root.findFileByRelativePath("src/main/kotlin")!!)
        val stdlib = Path.of(PathManager.getJarPathForClass(KotlinVersion::class.java) ?: error("no kotlin-stdlib jar"))
        PsiTestUtil.addLibrary(m, "kotlin-stdlib", stdlib.parent.toString(), stdlib.fileName.toString())
        IndexingTestUtil.waitUntilIndexesAreReady(project)
        return root.findFileByRelativePath("src/main/kotlin/Main.kt")!!
    }

    fun testNoSetupSdkBannerWithTheGoktSdk() {
        val ide = newModule("gokotlin.ide-e2e-io_writer.main")
        val file = kotlinFileIn(ide)
        withNullSdk(ide)
        val setupSdk = JavaUiBundle.message("project.sdk.not.defined")
        assertEquals("control: with no SDK (before P-223) the banner shows", setupSdk, banner(file))
        GoktModuleSdk.apply(project)
        assertTrue(hasGoktSdk(ide))
        val after = banner(file)
        // null in this fixture: the JPS module with a kotlin-stdlib library counts as configured, so no "Configure Kotlin" banner either
        // (Q177 c for a Gradle module is the owner check in docs/ide.md)
        assertNull("no banner with the gokotlin SDK", after)
        // nor the platform's SDK banners (SdkSetupNotificationProvider: Java's validator, the unknown-SDK one, ...)
        val sdkErrors = ProjectSdkSetupValidator.EP_NAME.extensionList.filter { it.isApplicableFor(project, file) }.mapNotNull { it.getErrorMessage(project, file) }
        assertEmpty(sdkErrors)
        withNullSdk(ide)
        assertEquals("control: the provider still reaches the SDK check", setupSdk, banner(file))
    }

    /** K2 (Analysis API) sees no `java.lang` / `java.util` class from a file of a module with the gokotlin SDK; with the JDK it does (control). */
    @OptIn(KaAllowAnalysisOnEdt::class)
    fun testK2FindsNoJdkClassWithTheGoktSdk() {
        val gokt = newModule("gokotlin.ide-e2e-io_writer.main")
        val jvm = newModule("gokotlin.app.main")
        val goktFile = kotlinFileIn(gokt)
        val jvmFile = kotlinFileIn(jvm)
        withJdk(gokt)
        withJdk(jvm)
        GoktModuleSdk.apply(project)
        assertTrue(hasGoktSdk(gokt))
        IndexingTestUtil.waitUntilIndexesAreReady(project)
        fun k2Finds(file: VirtualFile, fqName: String): Boolean {
            val kt = PsiManager.getInstance(project).findFile(file) as KtFile
            return allowAnalysisOnEdt { analyze(kt) { findClass(ClassId.topLevel(FqName(fqName))) != null } }
        }
        assertTrue("control: the JDK module sees java.lang.String", k2Finds(jvmFile, "java.lang.String"))
        for (name in listOf("java.lang.String", "java.lang.CharSequence", "java.util.Collection", "java.util.List")) {
            assertFalse("$name reaches the gokotlin module", k2Finds(goktFile, name))
        }
        assertTrue("kotlin.String still resolves (from the kotlin-stdlib library here)", k2Finds(goktFile, "kotlin.String"))
    }
}

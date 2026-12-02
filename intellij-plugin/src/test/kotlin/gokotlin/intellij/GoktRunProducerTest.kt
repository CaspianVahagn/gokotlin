package gokotlin.intellij

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** S8-09: `fun main` of a gokotlin project yields a gokotlin run configuration, the same file in a plain Kotlin module does not; the gutter icon follows the same rule. */
class GoktRunProducerTest : BasePlatformTestCase() {
    private val source = "fun helper() {}\n\nfun main(args: Array<String>) {\n    println(\"x\")\n}\n"

    private fun mainIdentifier(path: String): PsiElement {
        val psi = myFixture.addFileToProject(path, source)
        val offset = psi.text.indexOf("main") + 1
        return psi.findElementAt(offset)!!
    }

    private fun gokt(context: ConfigurationContext) =
        GoktRunConfigurationProducer().createConfigurationFromContext(context)?.configuration as? GoktRunConfiguration

    fun testProducerInGoktProject() {
        myFixture.addFileToProject("proj/go.mod", "module example.com/proj\n")
        val config = gokt(ConfigurationContext(mainIdentifier("proj/src/main/kotlin/Main.kt")))!!
        assertTrue(config.projectDir, config.projectDir.endsWith("/proj"))
        assertEquals("gokt proj", config.name)
    }

    /** The gutter runs the preferred configuration of all producers; in a gokotlin project that must be ours, not the Kotlin plugin's JVM / Gradle `MainKt.main()`. */
    fun testGoktConfigurationIsPreferredOverKotlinProducers() {
        myFixture.addFileToProject("proj/go.mod", "module example.com/proj\n")
        val context = ConfigurationContext(mainIdentifier("proj/src/main/kotlin/Main.kt"))
        val all = context.createConfigurationsFromContext().orEmpty()
        assertTrue(all.map { it.configuration.javaClass.simpleName }.toString(), all.isNotEmpty() && all.all { it.configuration is GoktRunConfiguration })
        assertTrue(context.configuration?.configuration is GoktRunConfiguration)
    }

    fun testNoConfigurationInPlainKotlinModule() {
        assertNull(gokt(ConfigurationContext(mainIdentifier("plain/src/main/kotlin/Main.kt"))))
    }

    fun testNoConfigurationOnOtherFunctions() {
        myFixture.addFileToProject("proj/go.mod", "module example.com/proj\n")
        val psi = myFixture.addFileToProject("proj/src/main/kotlin/Main.kt", source)
        assertNull(gokt(ConfigurationContext(psi.findElementAt(psi.text.indexOf("helper") + 1)!!)))
    }

    fun testGutterIconOnFunMainOnlyInGoktProject() {
        myFixture.addFileToProject("proj/go.mod", "module example.com/proj\n")
        val marker = GoktRunLineMarker()
        assertNotNull(marker.getInfo(mainIdentifier("proj/src/main/kotlin/Main.kt")))
        assertNull(marker.getInfo(mainIdentifier("plain/src/main/kotlin/Main.kt")))
    }
}

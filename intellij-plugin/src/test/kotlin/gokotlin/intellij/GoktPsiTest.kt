package gokotlin.intellij

import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.xdebugger.XDebuggerUtil

/** S8-11: what the Kotlin PSI says about a line: the breakpoint variants (line / lambda / method), inlined code, `this` and the user's part of a constructor. */
class GoktPsiTest : BasePlatformTestCase() {
    private val source = """
        open class Shape(val name: String) {
            val area: Int = compute()
            init {
                println("created")
            }
            open fun describe(): String = name
        }

        class Square : Shape("s")

        inline fun twice(f: () -> Int): Int {
            return f() + f()
        }

        fun main() {
            val xs = listOf(1, 2)
            val doubled = xs.map { it * 2 }
            xs.forEach {
                println(it)
            }
            val r = twice { 3 }
        }
    """.trimIndent() + "\n"

    private val main by lazy {
        file("proj/go.mod", "module example.com/proj\n")
        file("proj/src/main/kotlin/Main.kt", source)
    }

    private fun shape(line: Int): LineShape = GoktPsi.shape(project, FileDocumentManager.getInstance().getDocument(main)!!, line)

    private fun file(path: String, text: String) = myFixture.addFileToProject(path, text).virtualFile

    fun testLambdaAfterCodeOffersLineAndLambda() {
        assertTrue("xs.map { }", shape(16).lambdaAfterCode)
        assertTrue("xs.forEach {", shape(17).lambdaAfterCode)
        assertFalse("the body line of the lambda", shape(18).lambdaAfterCode)
        assertFalse("plain code", shape(15).lambdaAfterCode)
    }

    fun testFunctionLineIsAMethodBreakpointTarget() {
        val s = shape(5)
        assertEquals("describe", s.declaredFunction)
        assertEquals("Shape", s.declaredIn)
        assertEquals("Shape", s.enclosingClass)
        val top = shape(14)
        assertEquals("main", top.declaredFunction)
        assertNull(top.declaredIn)
        assertNull(shape(15).declaredFunction)
    }

    fun testInlineFunctionBodyHasNoGoCodeOfItsOwn() {
        assertTrue("return f() + f()", shape(11).insideInlineFunction)
        assertFalse("the header", shape(10).insideInlineFunction)
        assertFalse("main", shape(15).insideInlineFunction)
    }

    fun testInitCodeIsTheUsersPartOfAConstructor() {
        file("proj/go.mod", "module example.com/proj\n")
        val kt = file("proj/src/main/kotlin/Main.kt", source)
        val document = FileDocumentManager.getInstance().getDocument(kt)!!
        assertTrue("property initialiser", GoktPsi.isInitCode(project, document, 1))
        assertTrue("init block", GoktPsi.isInitCode(project, document, 3))
        assertFalse("member function", GoktPsi.isInitCode(project, document, 5))
        assertFalse("class header", GoktPsi.isInitCode(project, document, 0))
    }

    fun testVariantsOfALineAndOfAFunction() {
        file("proj/go.mod", "module example.com/proj\n")
        val kt = file("proj/src/main/kotlin/Main.kt", source)
        val type = GoktLineBreakpointType()
        fun variants(line: Int) = type.computeVariants(project, XDebuggerUtil.getInstance().createPosition(kt, line)!!).map { it.text }
        assertEquals(listOf("Line", "Lambda"), variants(16))
        assertEquals(listOf("Line", "Method describe"), variants(5))
        assertEquals(emptyList<String>(), variants(15))
        val method = type.computeVariants(project, XDebuggerUtil.getInstance().createPosition(kt, 5)!!).last().createProperties()!!
        assertEquals(BreakpointScope.METHOD, method.scope)
        assertEquals("describe", method.function)
        assertEquals(listOf("Shape", "Square"), method.classes)
    }

    fun testSupersOfTheClassesOfAFile() {
        file("proj/go.mod", "module example.com/proj\n")
        val kt = myFixture.addFileToProject("proj/src/main/kotlin/Main.kt", source) as org.jetbrains.kotlin.psi.KtFile
        assertEquals(listOf("Shape"), GoktPsi.declaredSupers(kt)["Square"])
        assertEquals(emptyList<String>(), GoktPsi.declaredSupers(kt)["Shape"])
    }
}

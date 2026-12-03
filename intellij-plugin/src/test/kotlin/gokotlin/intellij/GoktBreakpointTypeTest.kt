package gokotlin.intellij

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** S8-09: `canPutAt` is true for code lines of `.kt` files in gokotlin modules and nowhere else. */
class GoktBreakpointTypeTest : BasePlatformTestCase() {
    private val type = GoktLineBreakpointType()
    private val source = "import go.fmt.println\n\nfun main() {\n    val a = 1\n    // a comment\n    println(a)\n}\n"

    private fun file(path: String, text: String = source) = myFixture.addFileToProject(path, text).virtualFile

    fun testCodeLineInGoktProject() {
        file("proj/go.mod", "module example.com/proj\n")
        val kt = file("proj/src/main/kotlin/Main.kt")
        assertEquals("proj", GoktModules.projectDir(kt)?.name)
        assertTrue("val a = 1", type.canPutAt(kt, 3, project))
        assertTrue("println(a)", type.canPutAt(kt, 5, project))
        assertTrue("fun main", type.canPutAt(kt, 2, project))
    }

    fun testNoCodeLinesInGoktProject() {
        file("proj/go.mod", "module example.com/proj\n")
        val kt = file("proj/src/main/kotlin/Main.kt")
        assertFalse("import", type.canPutAt(kt, 0, project))
        assertFalse("blank", type.canPutAt(kt, 1, project))
        assertFalse("closing brace", type.canPutAt(kt, 6, project))
        assertFalse("beyond the end", type.canPutAt(kt, 40, project))
    }

    /** S8-11: a comment line takes a breakpoint, which is then marked invalid with a reason (BreakpointValidation). */
    fun testCommentLineIsAccepted() {
        file("proj/go.mod", "module example.com/proj\n")
        val kt = file("proj/src/main/kotlin/Main.kt")
        assertTrue("comment", type.canPutAt(kt, 4, project))
    }

    fun testPlainKotlinModuleIsNotGokotlin() {
        val kt = file("plain/src/main/kotlin/Main.kt")
        assertNull(GoktModules.projectDir(kt))
        assertFalse(type.canPutAt(kt, 3, project))
    }

    fun testOtherFilesOfAGoktProjectAreNotBreakpointTargets() {
        file("proj/go.mod", "module example.com/proj\n")
        assertFalse("Go file", type.canPutAt(file("proj/gen/Main.go", "package main\n\nfunc main() {\n\tx := 1\n}\n"), 3, project))
        assertFalse(".kt outside src/main/kotlin", type.canPutAt(file("proj/scripts/Tool.kt"), 3, project))
    }

    fun testHigherPriorityThanTheJvmType() {
        assertTrue(type.priority > 0)
    }
}

package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * P-315 (RW-03, ADR-0048 amendment P-315): a Kotlin member that implements a Go interface method may declare a result nullable where the stub declares it non-null
 * and checks it at the call (`@GoName(recv = "interface", nonNull = ...)`); every other return type mismatch of an override stays an error.
 */
class NilableResultOverrideTest {
    @TempDir
    lateinit var dir: Path

    private val stub = """
        package go.example.com.claims

        @gokotlin.GoName(name = "Date", pkg = "example.com/claims")
        public external class Date

        @gokotlin.GoName(name = "Time", pkg = "example.com/claims")
        public external class Time

        @gokotlin.GoName(name = "Claims", pkg = "example.com/claims")
        public external interface Claims {
            @gokotlin.GoName(name = "Exp", recv = "interface", error = true, results = 1, nonNull = "0")
            public fun exp(): Date

            @gokotlin.GoName(name = "Issuer", recv = "interface", error = true, results = 1)
            public fun issuer(): String

            @gokotlin.GoName(name = "Window", recv = "interface", results = 2, nonNull = "0")
            public fun window(): Pair<Date, Date>

            @gokotlin.GoName(name = "Done", recv = "interface", results = 1)
            public fun done(): Date
        }
    """.trimIndent() + "\n"

    /** The errors of [main] (the user's file `a.kt`) against the stub above, as `line:col message`. */
    private fun errors(main: String): List<String> {
        val stubPath = dir.resolve("claims.kt").also { it.writeText(stub) }
        val mainPath = dir.resolve("a.kt").also { it.writeText("import go.example.com.claims.*\n\n" + main.trimIndent() + "\n") }
        return FrontendBridge.analyze(listOf(mainPath), FrontendOptions(root = dir, stubSources = listOf(stubPath))).diagnostics
            .filter { it.severity == Severity.ERROR }
            .map { "${it.file}:${it.line}:${it.col} ${it.id}" }
    }

    @Test
    fun `a checked result may be nullable in an implementation, also inferred`() {
        assertEquals(
            listOf<String>(),
            errors(
                """
                class A : Claims {
                    override fun exp(): Date? = null
                    override fun issuer(): String = ""
                    override fun window(): Pair<Date?, Date> = Pair(null, Date())
                    override fun done(): Date = Date()
                }

                class B : Claims {
                    override fun exp() = if (issuer() == "") null else Date()
                    override fun issuer() = "b"
                    override fun window() = Pair(Date(), Date())
                    override fun done() = Date()
                }

                fun use(c: Claims, a: A): Int {
                    val d: Date = c.exp()
                    val n: Date? = a.exp()
                    return if (n == null) 0 else d.hashCode()
                }
                """,
            ),
        )
    }

    @Test
    fun `a result without the check, another type, Nothing, a Kotlin interface stay errors`() {
        assertEquals(
            listOf(
                "a.kt:5:28 RETURN_TYPE_MISMATCH_ON_OVERRIDE", // not checked: the Go error result is a String (never nil)
                "a.kt:6:28 RETURN_TYPE_MISMATCH_ON_OVERRIDE", // position 1 of the Pair is not checked
                "a.kt:7:26 RETURN_TYPE_MISMATCH_ON_OVERRIDE", // no nonNull at all
                "a.kt:11:25 RETURN_TYPE_MISMATCH_ON_OVERRIDE", // a nullable other type
                "a.kt:22:25 RETURN_TYPE_MISMATCH_ON_OVERRIDE", // a Kotlin interface
                "a.kt:28:18 RETURN_TYPE_MISMATCH_ON_OVERRIDE", // Nothing? inferred from null: no Go type
                "a.kt:30:18 RETURN_TYPE_MISMATCH_ON_OVERRIDE", // Pair<Nothing?, Date>
            ),
            errors(
                """
                class A : Claims {
                    override fun exp(): Date = Date()
                    override fun issuer(): String? = null
                    override fun window(): Pair<Date, Date?> = Pair(Date(), null)
                    override fun done(): Date? = null
                }

                class B : Claims {
                    override fun exp(): Time? = null
                    override fun issuer(): String = ""
                    override fun window(): Pair<Date, Date> = Pair(Date(), Date())
                    override fun done(): Date = Date()
                }

                interface Mine {
                    fun exp(): Date
                }

                class C : Mine {
                    override fun exp(): Date? = null
                }

                fun use(c: Claims, a: C): Date = a.exp() ?: c.exp()

                class D : Claims {
                    override fun exp() = null
                    override fun issuer() = ""
                    override fun window() = Pair(null, Date())
                    override fun done() = Date()
                }
                """,
            ),
        )
    }

    @Test
    fun `a call through the Go interface is non-null, through the implementation nullable`() {
        assertEquals(
            listOf("a.kt:10:23 RETURN_TYPE_MISMATCH"),
            errors(
                """
                class A : Claims {
                    override fun exp(): Date? = null
                    override fun issuer(): String = ""
                    override fun window(): Pair<Date?, Date> = Pair(null, Date())
                    override fun done(): Date = Date()
                }
                fun good(c: Claims): Date = c.exp()
                fun bad(a: A): Date = a.exp()
                """,
            ),
        )
    }
}

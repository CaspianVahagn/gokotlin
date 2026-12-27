package gokotlin.backend.codegen

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** P-746: every method of [EOF_LATER] is known with nullable and non-null slice types (ADR-0054). */
class EofLaterShapeTest {
    private val bytes = "kotlin.ByteArray"

    @Test
    fun everyEntryWithEveryNullabilityOfItsSlices() {
        for ((name, shape) in EOF_LATER) {
            val types = shape.first + shape.second
            // each combination of nullable and non-null for the slice positions (parameters and result)
            val slices = types.indices.filter { types[it] == bytes }
            for (mask in 0 until (1 shl slices.size)) {
                val typed = types.mapIndexed { i, t -> t to (i in slices && mask and (1 shl slices.indexOf(i)) != 0) }
                assertTrue(hasEofLaterShape(name, typed.dropLast(1), typed.last()), "$name $typed")
            }
        }
    }

    @Test
    fun aNullableScalarIsAGoPointerAndAnotherShape() {
        for ((name, shape) in EOF_LATER) {
            val plain = (shape.first + shape.second).map { it to false }
            for (i in plain.indices.filter { plain[it].first != bytes }) {
                val typed = plain.toMutableList().also { it[i] = it[i].first to true }
                assertFalse(hasEofLaterShape(name, typed.dropLast(1), typed.last()), "$name $typed")
            }
            assertFalse(hasEofLaterShape(name, plain.dropLast(2), plain.last()), "$name with a parameter less")
        }
        assertFalse(hasEofLaterShape("Write", listOf(bytes to true), "kotlin.Int" to false))
    }
}

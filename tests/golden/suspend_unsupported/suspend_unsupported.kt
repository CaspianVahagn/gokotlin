import kotlinx.coroutines.runBlocking

// what a suspend function cannot be (P-27): a callable reference, an operator, a SAM
// (a suspend delegate operator, `suspend operator fun getValue`, is already an error of the frontend)
suspend fun twice(a: Int): Int = a * 2

class Money(val cents: Int) {
    suspend operator fun plus(other: Money): Money = Money(cents + twice(other.cents))
}

fun interface Task {
    suspend fun run(): Int
}

fun reference() = runBlocking {
    val f = ::twice
    println(f(2))
}

fun operators() = runBlocking {
    println((Money(1) + Money(2)).cents)
}

fun sam() = runBlocking {
    val task = Task { twice(4) }
    println(task.run())
}

fun main() {
    reference()
    operators()
    sam()
}

// Channel variance and modes (ADR-0029 section 6, Q154): invariant types, no UNLIMITED / CONFLATED
import kotlinx.coroutines.channels.*

open class Animal
class Dog : Animal()

fun feed(animals: ReceiveChannel<Animal>) { animals.tryReceive() }

fun invariant(dogs: Channel<Dog>) {
    feed(dogs)
}

fun modes() {
    val a = Channel<Int>(Channel.UNLIMITED)
    val b = Channel<Int>(Channel.CONFLATED)
}

fun main() {
    modes()
}

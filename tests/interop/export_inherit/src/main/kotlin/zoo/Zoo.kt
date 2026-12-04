package zoo

import shapes.Animal
import shapes.Named

class Cat(name: String) : Animal(name) {
    override fun sound(): String = "meow"
}

// an open class that extends an open class of another package, and a class below it: two levels of `self` in two packages
open class Pet(name: String, val owner: String) : Animal(name) {
    override fun sound(): String = "purr"
}

class Kitten(name: String, owner: String) : Pet(name, owner) {
    override fun sound(): String = "mew (" + super.sound() + ")"
}

class Robot(val id: Int) : Named {
    override val label: String get() = "robot-$id"
}

// overrides the default body and calls the one of the interface
class Polite(val who: String) : Named {
    override val label: String get() = who
    override fun greet(): String = "Dear " + super.greet()
}

fun all(): List<String> = listOf(Cat("tom").describe(), Kitten("kit", "ann").describe(), Robot(7).greet(), Polite("sir").shout())

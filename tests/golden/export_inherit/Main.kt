package app

import shapes.Animal
import shapes.introduce
import shapes.welcome
import zoo.Cat
import zoo.Kitten
import zoo.Polite
import zoo.Robot
import zoo.all

class Fox : Animal("fox") {
    override fun sound(): String = "ring-ding"
}

fun main() {
    println(introduce(Cat("tom")))
    println(introduce(Kitten("kit", "ann")))
    println(introduce(Fox()))
    println(welcome(Robot(7)))
    println(welcome(Polite("sir")))
    println(all())
}

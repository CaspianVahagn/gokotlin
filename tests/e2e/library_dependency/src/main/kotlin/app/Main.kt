package app

import shop.dsl.Cart
import shop.dsl.Item
import shop.dsl.book
import shop.dsl.buildCart
import shop.dsl.gadget
import shop.dsl.label
import shop.dsl.priced

fun describe(item: Item): String = when (item) {
    is Item.Book -> "book ${item.name} ${item.pages}p"
    is Item.Gadget -> "gadget ${item.name} ${item.watts}W"
    Item.Gift -> "gift"
}

fun weight(item: Item): Int = when (item) {
    is Item.Book -> item.pages / 10
    is Item.Gadget -> item.watts
    Item.Gift -> 1
}

fun main() {
    val c: Cart = buildCart("ann") {
        book("kotlin")
        book("go", pages = 300)
        gadget("lamp")
        gadget("fan", watts = 40, label = "cooler")
        add(Item.Gift)
    }
    println("owner ${c.owner}, ${c.items.size} items")
    for (i in c.items) println(describe(i))
    println("priced ${c.priced { weight(it) }}")
    println("priced twice ${c.priced { weight(it) * 2 }}")
    println(label("kotlin"))
}

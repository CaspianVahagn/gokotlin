package store

import shop.dsl.Cart
import shop.dsl.Item
import shop.dsl.book
import shop.dsl.buildCart
import shop.dsl.gadget
import shop.dsl.priced

fun starter(owner: String): Cart = buildCart(owner) {
    book("intro")
    gadget("lamp", watts = 12)
    add(Item.Gift)
}

fun kinds(c: Cart): List<String> = c.items.map {
    when (it) {
        is Item.Book -> "book"
        is Item.Gadget -> "gadget"
        Item.Gift -> "gift"
    }
}

fun price(c: Cart): Int = c.priced { if (it is Item.Gift) 0 else 3 }

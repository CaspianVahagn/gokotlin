package shop.dsl

/** The sealed type of the library: an application's `when` over it is exhaustive without an `else`. */
sealed class Item(val name: String) {
    class Book(name: String, val pages: Int) : Item(name)
    class Gadget(name: String, val watts: Int) : Item(name)
    object Gift : Item("gift")
}

class Cart internal constructor(val owner: String) {
    val items = mutableListOf<Item>()
    fun add(item: Item) { items.add(item) }

    /** Not part of the API: an application that calls it is an error (the negative case lives in the CLI tests). */
    internal fun secretCount(): Int = items.size
}

/** A receiver-lambda DSL: `buildCart("ann") { book("kotlin") }`. */
fun buildCart(owner: String, build: Cart.() -> Unit): Cart {
    val c = Cart(owner)
    c.build()
    return c
}

/** Default arguments across the dependency boundary. */
fun Cart.book(name: String, pages: Int = 100) { add(Item.Book(name, pages)) }

fun Cart.gadget(name: String, watts: Int = 5, label: String = "gadget:$name") { add(Item.Gadget(label, watts)) }

private val labelPrefix = "shop"
internal fun labelSeparator() = ":"

/** P-230: a default that names a private and an internal declaration of the library: the application's call passes the library's `LabelDefaultPrefix()`. */
fun label(item: String, prefix: String = labelPrefix + labelSeparator()) = prefix + item

@PublishedApi
internal fun roundUp(x: Int): Int = (x + 4) / 5 * 5

/** An inline function: its body is compiled into the application, which also reaches the `@PublishedApi internal` function below through it. */
inline fun Cart.priced(price: (Item) -> Int): Int {
    var total = 0
    for (i in items) total += price(i)
    return roundUp(total)
}

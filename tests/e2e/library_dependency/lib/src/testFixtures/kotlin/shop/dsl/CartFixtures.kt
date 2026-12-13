package shop.dsl

/** P-307: a test fixture of the library; the tests of a project that depends on it by `path:` compile it with their own. It sees the library's `internal` constructor. */
fun fixtureCart(owner: String): Cart {
    val c = Cart(owner)
    c.add(Item.Gift)
    return c
}

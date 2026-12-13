// Multi-dollar string interpolation (Kotlin 2.2+): `$$"""...` makes `$` literal and `$$name` / `$${expr}` the interpolation,
// so JSON and JSON Schema need no escapes. (`trimIndent()` is P-301, `::class.simpleName` P-302.)
fun schema(simpleName: String?, qualifiedName: String?): String = $$"""
    {
      "$schema": "https://json-schema.org/draft/2020-12/schema",
      "$id": "https://example.com/product.schema.json",
      "$dynamicAnchor": "meta",
      "title": "$${simpleName ?: qualifiedName ?: "unknown"}",
      "type": "object"
    }
    """

fun order(id: Int, item: String, price: Double): String = $$"""{"id": $$id, "item": "$$item", "price": $$price, "currency": "$"}"""

fun main() {
    println(schema(null, "app.Product"))
    println(schema("Product", null))
    println(schema(null, null))
    println(order(7, "cup", 4.5))
    val price = 12
    // three dollars: `$$` stays literal, `$$$price` interpolates
    println($$$"""{"$$ref": "#/price", "value": $$$price}""")
    // a single-line (not raw) multi-dollar string
    println($$"price: $$price $, template text ${literal}")
}

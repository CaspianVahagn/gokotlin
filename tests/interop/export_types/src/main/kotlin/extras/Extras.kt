package extras

import shapes.Handler
import shapes.Named

// A second Kotlin package: the library is multi-package, so the type of a `fun interface` (HandlerFunc) and of an object (RegistryType) are exported names.

fun shoutName(n: Named): String = n.name.uppercase()

fun twice(h: Handler, x: Int): Int = h.handle(h.handle(x))

fun doubler(): Handler = Handler { it * 2 }

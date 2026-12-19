package app.util

import lib.double

// a second package of the program: an inline function of the library inlined here
fun twice(x: Int) = double(x) + double(x)

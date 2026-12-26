package space

value class V(val x: Double, val y: Double)

operator fun Double.times(v: V) = V(this * v.x, this * v.y)

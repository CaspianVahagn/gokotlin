// P-879: constant operations that Go checks when it compiles (an index, a slice, a division by zero, a size): in an initialiser they fail when it runs, as in a function.
const val ZERO = 0
const val S = "abc"
object C0 { val x = "abc".substring(5) }
object C1 { val x = "abc".substring(2, 1) }
object C2 { val x = "abc"[7] }
object C3 { val x = "abc"[-1] }
object C4 { val x = "abc".substring(-1) }
object C5 { val x = listOf(1, 2)[5] }
object C6 { val x = listOf(1, 2)[-1] }
object C7 { val x = arrayOf(1)[3] }
object C8 { val x = arrayOf(1, 2)[-1] }
object C9 { val x = intArrayOf(1, 2)[-1] }
object C10 { val x = intArrayOf(1, 2)[2] }
object C11 { val x = 1 / ZERO }
object C12 { val x = 10 % ZERO }
object C13 { val x = 5L / 0L }
object C14 { val x = 7 % (ZERO + 0) }
object C15 { val x = IntArray(-1).size }
object C16 { val x = "x".repeat(-1) }
object C17 { val x = listOf(1).subList(1, 0) }
object C18 { val x = listOf(1, 2).subList(0, 9) }
object C19 { val x = "abc".subSequence(0, 9) }
object C20 { val x = "abc".removeRange(2, 9) }
object C21 { val x = CharArray(3)[4] }
object C22 { val x = "abc".elementAt(4) }
object C23 { val x = S.substring(5) }
object C24 { val x = S[9] }
object C25 { val x = "abc".toInt() }
object C26 { val x = mutableListOf(1).removeAt(4) }
object C27 { val x = listOf(1, 2).elementAt(7) }
object C28 { val x = IntArray(2).copyOfRange(1, 5).size }
object C29 { val x = "abc".toCharArray()[5] }
object C30 { val x = ByteArray(2)[3] }
object C31 { val x = arrayOfNulls<String>(2)[5] }
object C32 { val x = ArrayList<Int>(-1).size }
object C33 { val x = "abc".replaceRange(1, 9, "x") }
object C34 { val x = "abc".padEnd(-1) }
object C35 { val x = "abc".drop(-1) }
object C36 { val x = listOf(1).take(-1) }
object C38 { val x = 5.coerceIn(3, 1) }
object C39 { val x = "abc".chunked(0) }
object C40 { val x = Array(-1) { it }.size }
object C41 { val x = MutableList(-1) { it }.size }
object C42 { val x = List(-2) { it }.size }
object C43 { val x = emptyList<Int>()[0] }
object C44 { val x = "".first() }
object C45 { val x = ""[0] }
object C46 { val x = "abc".last { it == 'z' } }
object C47 { val x = 'a'.digitToInt() }
object C48 { val x = 40.digitToChar() }
object C49 { val x = "zz".toInt(99) }
object C50 { val x = 1 / (2 - 2) }
object C51 { val x = UInt.MAX_VALUE / 0u }
fun tr(f: () -> Any?) { try { println(f()) } catch (e: Throwable) { println(if (e is ExceptionInInitializerError) "EIIE " + (e.cause is RuntimeException) else "other") } }
fun main() {
  print("0 "); tr { C0.x }
  print("1 "); tr { C1.x }
  print("2 "); tr { C2.x }
  print("3 "); tr { C3.x }
  print("4 "); tr { C4.x }
  print("5 "); tr { C5.x }
  print("6 "); tr { C6.x }
  print("7 "); tr { C7.x }
  print("8 "); tr { C8.x }
  print("9 "); tr { C9.x }
  print("10 "); tr { C10.x }
  print("11 "); tr { C11.x }
  print("12 "); tr { C12.x }
  print("13 "); tr { C13.x }
  print("14 "); tr { C14.x }
  print("15 "); tr { C15.x }
  print("16 "); tr { C16.x }
  print("17 "); tr { C17.x }
  print("18 "); tr { C18.x }
  print("19 "); tr { C19.x }
  print("20 "); tr { C20.x }
  print("21 "); tr { C21.x }
  print("22 "); tr { C22.x }
  print("23 "); tr { C23.x }
  print("24 "); tr { C24.x }
  print("25 "); tr { C25.x }
  print("26 "); tr { C26.x }
  print("27 "); tr { C27.x }
  print("28 "); tr { C28.x }
  print("29 "); tr { C29.x }
  print("30 "); tr { C30.x }
  print("31 "); tr { C31.x }
  print("33 "); tr { C33.x }
  print("34 "); tr { C34.x }
  print("35 "); tr { C35.x }
  print("36 "); tr { C36.x }
  print("38 "); tr { C38.x }
  print("39 "); tr { C39.x }
  print("40 "); tr { C40.x }
  print("41 "); tr { C41.x }
  print("42 "); tr { C42.x }
  print("43 "); tr { C43.x }
  print("44 "); tr { C44.x }
  print("45 "); tr { C45.x }
  print("46 "); tr { C46.x }
  print("47 "); tr { C47.x }
  print("48 "); tr { C48.x }
  print("49 "); tr { C49.x }
  print("50 "); tr { C50.x }
  print("51 "); tr { C51.x }
}

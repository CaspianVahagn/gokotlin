// P-879: as init_constant_operations_object, for companions.
const val ZERO = 0
const val S = "abc"
class C0 { companion object { val x = "abc".substring(5) } }
class C1 { companion object { val x = "abc".substring(2, 1) } }
class C2 { companion object { val x = "abc"[7] } }
class C3 { companion object { val x = "abc"[-1] } }
class C4 { companion object { val x = "abc".substring(-1) } }
class C5 { companion object { val x = listOf(1, 2)[5] } }
class C6 { companion object { val x = listOf(1, 2)[-1] } }
class C7 { companion object { val x = arrayOf(1)[3] } }
class C8 { companion object { val x = arrayOf(1, 2)[-1] } }
class C9 { companion object { val x = intArrayOf(1, 2)[-1] } }
class C10 { companion object { val x = intArrayOf(1, 2)[2] } }
class C11 { companion object { val x = 1 / ZERO } }
class C12 { companion object { val x = 10 % ZERO } }
class C13 { companion object { val x = 5L / 0L } }
class C14 { companion object { val x = 7 % (ZERO + 0) } }
class C15 { companion object { val x = IntArray(-1).size } }
class C16 { companion object { val x = "x".repeat(-1) } }
class C17 { companion object { val x = listOf(1).subList(1, 0) } }
class C18 { companion object { val x = listOf(1, 2).subList(0, 9) } }
class C19 { companion object { val x = "abc".subSequence(0, 9) } }
class C20 { companion object { val x = "abc".removeRange(2, 9) } }
class C21 { companion object { val x = CharArray(3)[4] } }
class C22 { companion object { val x = "abc".elementAt(4) } }
class C23 { companion object { val x = S.substring(5) } }
class C24 { companion object { val x = S[9] } }
class C25 { companion object { val x = "abc".toInt() } }
class C26 { companion object { val x = mutableListOf(1).removeAt(4) } }
class C27 { companion object { val x = listOf(1, 2).elementAt(7) } }
class C28 { companion object { val x = IntArray(2).copyOfRange(1, 5).size } }
class C29 { companion object { val x = "abc".toCharArray()[5] } }
class C30 { companion object { val x = ByteArray(2)[3] } }
class C31 { companion object { val x = arrayOfNulls<String>(2)[5] } }
class C32 { companion object { val x = ArrayList<Int>(-1).size } }
class C33 { companion object { val x = "abc".replaceRange(1, 9, "x") } }
class C34 { companion object { val x = "abc".padEnd(-1) } }
class C35 { companion object { val x = "abc".drop(-1) } }
class C36 { companion object { val x = listOf(1).take(-1) } }
class C38 { companion object { val x = 5.coerceIn(3, 1) } }
class C39 { companion object { val x = "abc".chunked(0) } }
class C40 { companion object { val x = Array(-1) { it }.size } }
class C41 { companion object { val x = MutableList(-1) { it }.size } }
class C42 { companion object { val x = List(-2) { it }.size } }
class C43 { companion object { val x = emptyList<Int>()[0] } }
class C44 { companion object { val x = "".first() } }
class C45 { companion object { val x = ""[0] } }
class C46 { companion object { val x = "abc".last { it == 'z' } } }
class C47 { companion object { val x = 'a'.digitToInt() } }
class C48 { companion object { val x = 40.digitToChar() } }
class C49 { companion object { val x = "zz".toInt(99) } }
class C50 { companion object { val x = 1 / (2 - 2) } }
class C51 { companion object { val x = UInt.MAX_VALUE / 0u } }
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

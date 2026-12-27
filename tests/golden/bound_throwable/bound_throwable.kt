// P-720: a type parameter bounded by `Throwable`, a stdlib exception or an open exception class of the program reads `message` and `cause`
interface Named { val name: String }
open class AppEx(override val message: String?, cause: Throwable? = null) : Exception(message, cause)
class SubEx : AppEx("sub"), Named { override val name = "n" }
class Other(msg: String) : IllegalStateException(msg)
fun <T : Throwable> len(t: T) = t.message?.length
fun <T : Exception> msg(t: T): String? = t.message
fun <T : Throwable> cause(t: T) = t.cause?.message
fun <T : IllegalStateException> ise(t: T): String = "${t.message} ${t.cause}"
fun <T : AppEx> app(t: T): String = "${t.message} ${t.cause?.message}"
fun <T> both(t: T) where T : Throwable, T : Named = t.name + " " + t.message
fun <T : Throwable?> nul(t: T) = "${t?.message} ${t == null}"
fun <T : Throwable> raise(t: T): Nothing = throw t
fun <T : Throwable> text(t: T) = t.toString()
fun <T : Throwable> asThrowable(t: T): Throwable = t
fun <T : Throwable> kind(t: T) = when (t) { is AppEx -> "app"; is IllegalStateException -> "ise"; else -> "other" }
fun <T : Throwable> suppressed(t: T): Int { t.addSuppressed(Exception("s")); return 1 }
fun <T : Throwable> caught(t: T) = try { throw t } catch (e: Exception) { "caught " + e.message } catch (e: Throwable) { "throwable ${e.message}" }
class Holder<T : Throwable>(val t: T) { fun m() = t.message; val why: Throwable? get() = t.cause }
fun <T : Throwable> T.describe() = "D " + message + " " + localized()
fun <T : Throwable> T.localized() = message
fun main() {
    println(len(Exception("four"))); println(len(RuntimeException())); println(msg(AppEx("a"))); println(cause(AppEx("a", Error("why")))); println(cause(Error()))
    println(ise(Other("o"))); println(ise(IllegalStateException("i"))); println(app(SubEx())); println(both(SubEx())); println(nul(null)); println(nul(Error("e"))); val x: AppEx? = null; println(nul(x))
    try { raise(Other("thrown")) } catch (e: IllegalStateException) { println(e.message) }
    println(text(Error("t")).substringAfterLast('.')); println(asThrowable(Error("u")).message); println(kind(SubEx())); println(kind(Other(""))); println(kind(Error()))
    println(suppressed(Error("m"))); println(caught(AppEx("c"))); println(caught(Error("d"))); println(Holder(AppEx("h")).m()); println(Holder(Error("h")).why?.message); println(SubEx().describe())
}

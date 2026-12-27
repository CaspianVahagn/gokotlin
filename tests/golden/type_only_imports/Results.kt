package holders

fun bufferOf(page: Page): StringBuilder = page.text
fun lockOf(g: Guarded): Mutex2 = g.lock

// P-697: the interface is in one package, the class that is AutoCloseable and the calls in others
package lib

interface Shut { fun close() }

open class Base { fun close() { println("Base closed") } }

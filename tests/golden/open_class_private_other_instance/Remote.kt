package remote

import base.Counter
import base.Mid

// subclasses of another Go package: they embed the struct and have `counterBase()` through it
class Remote(start: Int) : Counter(start) {
    override fun describe(): String = "remote " + super.describe()
}

class RemoteMid(start: Int) : Mid(start)

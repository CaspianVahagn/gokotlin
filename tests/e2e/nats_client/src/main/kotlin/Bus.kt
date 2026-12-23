package bus

import go.github.com.nats_io.nats.go.Conn
import go.github.com.nats_io.nats.go.Msg

/** Answers every message on [subject] with [reply] of its text (a queue of one worker per name). */
fun answer(nc: Conn, subject: String, reply: (String) -> String) {
    nc.queueSubscribe(subject, "workers") { m: Msg ->
        m.respond(reply(m.data.decodeToString()).toByteArray())
    }
}

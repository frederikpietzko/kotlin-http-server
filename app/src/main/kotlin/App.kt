package com.github.frederikpietzko.app

import com.github.frederikpietzko.server.Server
import kotlinx.serialization.Serializable

@Serializable
data class Hello(
    val hello: String
)

fun main() {
    Server {
        get("/") {
            send(Hello("hello"))
        }
        post("/testing") {
            val body = receive<Hello>()
            send(body)
        }
    }.start()
}


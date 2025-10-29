package com.github.frederikpietzko.server

import com.github.frederikpietzko.utils.LOOM
import com.github.frederikpietzko.utils.Logging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.LinkedList
import java.util.Queue
import java.util.function.IntFunction
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.component3
import kotlin.coroutines.CoroutineContext
import kotlin.text.split

class Server private constructor(
    private val coroutineScope: CoroutineScope,
    private val serverSocket: ServerSocket,
) {
    private lateinit var routing: Routing

    companion object : Logging() {
        operator fun invoke(
            dispatcher: CoroutineDispatcher = Dispatchers.LOOM,
            coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
            serverSocket: ServerSocket = ServerSocket(8080),
            block: Routing.() -> Unit
        ) = Server(
            coroutineScope = coroutineScope,
            serverSocket = serverSocket
        ).apply {
            routing = Routing().apply(block)
        }
    }

    fun start() {
        logger.info("Starting server...")
        while (true) {
            val socket = serverSocket.accept()
            coroutineScope.launch {
                socket.accept()
            }
        }
    }

    private suspend fun Socket.accept() {
        val call = Call(this, coroutineScope)
        call.init()
        val handler = routing.routes[call.request.method to call.request.path]
        if (handler != null) {
            call.handler()
        } else {
            close()
            TODO("404")
        }
    }
}

typealias Handler = suspend Call.() -> Unit

open class Routing {
    private val _routes = mutableMapOf<Pair<Method, String>, Handler>()
    internal val routes: Map<Pair<Method, String>, Handler> get() = _routes

    fun route(prefix: String, block: Routing.() -> Unit) {
        val routing = Routing()
        _routes.putAll(
            routing._routes.mapKeys { (key, _) ->
                val (method, nestedPrefix) = key
                method to "$prefix$nestedPrefix"
            }
        )
    }

    fun get(prefix: String, handler: Handler) {
        _routes[Method.GET to prefix] = handler
    }

    fun post(prefix: String, handler: Handler) {
        _routes[Method.POST to prefix] = handler
    }

    fun put(prefix: String, handler: Handler) {
        _routes[Method.PUT to prefix] = handler
    }

    fun patch(prefix: String, handler: Handler) {
        _routes[Method.PATCH to prefix] = handler
    }

    fun delete(prefix: String, handler: Handler) {
        _routes[Method.DELETE to prefix] = handler
    }
}

data class Route(
    val prefix: String,
    val method: Method,
    val handler: Handler? = null,
    val subroutes: Routing.() -> Unit,
)


val Socket.inputReader
    get() =
        getInputStream()
            .let(::InputStreamReader)
            .let(::BufferedReader)

val Socket.outputWriter
    get() = getOutputStream()
        .let(::OutputStreamWriter)
        .let(::BufferedWriter)


class Call(
    private val socket: Socket,
    private val scope: CoroutineScope,
    private val inputReader: BufferedReader = socket.inputReader,
    private val outputWriter: BufferedWriter = socket.outputWriter
) : CoroutineScope by scope {
    internal lateinit var request: Request
        private set
    private var status: Int = 200
    private var reason: String = "OK"
    private val headers = WriteableHeaders(
        Header("Content-Type", "application/json"),
        Header("Connection", "close")
    )

    internal suspend fun init() = withContext(scope.coroutineContext) {
        val lines: MutableList<String> = mutableListOf()
        while (true) {
            val line = inputReader.readLine()
            if (line.isBlank()) break
            lines.add(line)
        }
        request = Request.create(
            headerLines = lines,
            reader = inputReader,
            coroutineContext = scope.coroutineContext,
        )
    }

    suspend fun receiveRaw(): CharArray = request.read()
    suspend inline fun <reified T : Any> receive(): T {
        val body = receiveRaw()
        return Json.decodeFromString<T>(String(body))
    }

    fun status(status: Int = 200): Call {
        this.status = status
        return this
    }

    fun reason(reason: String): Call {
        this.reason = reason
        return this
    }

    fun header(header: Header): Call {
        headers.add(header)
        return this
    }

    suspend fun send() = send(null)
    suspend inline fun <reified T : Any> send(body: T) {
        send(Json.encodeToString(body).toCharArray())
    }

    suspend fun send(res: CharArray?) = withContext(scope.coroutineContext) {
        if (res != null) {
            headers.add(Header("Content-Length", "${res.size}"))
        } else {
            headers.add(Header("Content-Length", "0"))
        }
        ResponseWriter(
            writer = outputWriter,
            headers = headers,
            body = res,
            status = status,
            reason = reason,
        ).write()
        socket.close()
    }
}

class ResponseWriter(
    private val writer: BufferedWriter,
    private val headers: Headers,
    private val status: Int,
    private val reason: String,
    private val body: CharArray?,
) {
    fun write() {
        statusLine()
        headers(headers)
        empty()
        if (body != null) {
            writeBody(body)
        }
        writer.close()
    }

    private fun statusLine() {
        writer.write(buildString {
            append("HTTP/1.1 ")
            append(status)
            append(" $reason")
            append("\r\n")
        })
    }

    private fun headers(headers: Headers) = headers.forEach { header(it) }
    private fun header(header: Header) {
        writer.write(buildString {
            append(header.key)
            append(':')
            append(' ')
            append(header.value)
            append('\r')
            append('\n')
        })
    }

    private fun empty() {
        writer.write("\r\n")
    }

    private fun writeBody(body: CharArray) {
        writer.write(body)
    }
}

enum class Method {
    GET, POST, PATCH, PUT, DELETE, OPTION
}

enum class Protocol(val value: String) {
    HTTP_1_1("HTTP/1.1"),
    HTTP_1_2("HTTP/1.2"),
    HTTP_2_1("HTTP/2.1"),
    HTTP_2_2("HTTP/2.2");

    companion object {
        @JvmStatic
        fun fromValue(value: String): Protocol = requireNotNull(entries.find { it.value == value }) {
            "Protocol $value not found"
        }
    }
}

sealed interface ContentType {
    val value: String

    enum class Application(
        override val value: String
    ) : ContentType {
        JSON("application/json"),
        XML("application/xml");

        companion object {
            @JvmStatic
            fun fromValue(value: String): ContentType = requireNotNull(entries.find { it.value == value }) {
                "Application Content Type $value not found"
            }
        }
    }
}

class Header(key: String, value: String) {
    val key: String = key.trim()
    val value: String = value.trim()

    constructor(pair: Pair<String, String>) : this(pair.first, pair.second)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Header

        if (key != other.key) return false
        if (value != other.value) return false

        return true
    }

    override fun hashCode(): Int {
        var result = key.hashCode()
        result = 31 * result + value.hashCode()
        return result
    }

    override fun toString(): String {
        return "Header(key='$key', value='$value')"
    }
}

class WriteableHeaders(override val headers: MutableList<Header> = mutableListOf()) : Headers(headers),
    MutableList<Header> by headers {
    constructor(vararg headers: Header) : this(mutableListOf(*headers))
    constructor(headers: Collection<String>) : this(
        headers.map { val (key, value) = it.split(":"); Header(key, value) }.toMutableList()
    )
}

@Suppress("OVERRIDE_DEPRECATION")
open class Headers(
    protected open val headers: List<Header>,
) : List<Header> by headers {
    override fun <T : Any?> toArray(generator: IntFunction<Array<out T?>?>?): Array<out T?>? {
        return super.toArray(generator)
    }

    constructor(vararg items: Header) : this(items.toList())
    constructor(headers: Collection<String>) : this(
        headers.map { val (key, value) = it.split(":"); Header(key, value) }
    )

    val contentType: ContentType?
        get() = headers
            .find { it.key == "Content-Type" }
            ?.let { ContentType.Application.fromValue(it.value) }

    val contentLength: Int?
        get() = headers
            .find { it.key == "Content-Length" }
            ?.value?.toInt()
}


data class Request(
    val method: Method,
    val path: String,
    val protocol: Protocol,
    val headers: Headers,
    private val reader: BufferedReader,
    private val coroutineContext: CoroutineContext,
) {

    suspend fun read(): CharArray {
        val contentLength = headers.contentLength ?: return CharArray(0)
        return withContext(coroutineContext) {
            val chars = CharArray(contentLength)
            reader.read(chars)
            chars
        }
    }

    companion object {
        @JvmStatic
        fun create(
            headerLines: Collection<String>,
            reader: BufferedReader,
            coroutineContext: CoroutineContext
        ): Request {
            val queue: Queue<String> = LinkedList(headerLines)
            val first = queue.poll() // request line, rest is
            check(!first.isNullOrBlank()) { "WTF Dude" }
            val (method, path, protocol) = first.split(' ')
            return Request(
                method = Method.valueOf(method.uppercase()),
                path = path,
                protocol = Protocol.fromValue(protocol),
                headers = Headers(queue),
                reader = reader,
                coroutineContext = coroutineContext,
            )
        }
    }
}

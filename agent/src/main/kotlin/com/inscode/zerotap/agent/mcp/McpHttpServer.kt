package com.inscode.zerotap.agent.mcp

import com.inscode.zerotap.agent.api.mcp.McpEndpoint
import com.inscode.zerotap.agent.api.mcp.McpTools
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.options
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.io.readByteArray
import timber.log.Timber

/**
 * Lets assistants on the same network reach [McpEndpoint]: POST /mcp, the protocol's "streamable
 * HTTP" without streams.
 */
class McpHttpServer(private val preferences: McpServerPreferences, tools: McpTools) {
    private val endpoint = McpEndpoint(tools) { preferences.config.value.accessToken }
    private var server: EmbeddedServer<*, *>? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunningFlow: StateFlow<Boolean> = _isRunning.asStateFlow()
    val isRunning: Boolean get() = _isRunning.value

    @Synchronized
    fun start() {
        if (server != null) return
        val port = preferences.config.value.port
        try {
            server = embeddedServer(CIO, port = port, host = "0.0.0.0") {
                routing {
                    get("/health") { call.respondText("OK", ContentType.Text.Plain) }
                    mcp("/mcp")
                    mcp("/")
                }
            }.also { it.start(wait = false) }
            _isRunning.value = true
            Timber.i("McpHttpServer: listening on port $port")
        } catch (e: Exception) {
            Timber.e(e, "McpHttpServer: could not start on port $port")
            server = null
        }
    }

    @Synchronized
    fun stop() {
        runCatching { server?.stop(gracePeriodMillis = 300, timeoutMillis = 1000) }.onFailure { Timber.w(it, "McpHttpServer: stop failed") }
        server = null
        _isRunning.value = false
    }

    fun restart() {
        stop()
        start()
    }

    private fun Route.mcp(path: String) {
        post(path) {
            val body = call.bodyOrNull() ?: return@post call.respond(HttpStatusCode.PayloadTooLarge)
            val reply = endpoint.answer(call.request.header(HttpHeaders.Authorization), body)
            val status = HttpStatusCode.fromValue(reply.status)
            reply.body?.let { call.respondText(it, ContentType.Application.Json, status) } ?: call.respond(status)
        }
        // No stream to open and no session to end: the protocol's way to say so
        get(path) { call.respond(HttpStatusCode.MethodNotAllowed) }
        delete(path) { call.respond(HttpStatusCode.MethodNotAllowed) }
        options(path) { call.response.headers.append(HttpHeaders.Allow, "POST, OPTIONS"); call.respond(HttpStatusCode.OK) }
    }

    /** The request's text; null when it is longer than any this protocol needs. Anyone on the network can send one, also without the key. */
    private suspend fun ApplicationCall.bodyOrNull(): String? =
        receiveChannel().readRemaining(MAX_BODY + 1L).readByteArray().takeIf { it.size <= MAX_BODY }?.decodeToString()

    private companion object {
        const val MAX_BODY = 1_000_000
    }
}

package studio.svm.idea

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.nayuki.qrcodegen.QrCode
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Base64
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val DEPLOY_REQUEST_TTL_MILLIS = 10 * 60 * 1000L
private const val MAX_RESULT_BODY_BYTES = 64 * 1024

internal data class MobileDeployRequestData(
    val id: String,
    val contractName: String,
    val rpcUrl: String,
    val depositLamports: String,
    val bytecodeBase64: String,
    val bytecodeHash: String,
    val bytecodeLength: Int,
    val manifestJson: String,
    val expiresAtUnixMillis: Long
)

internal data class MobileDeployServerHandle(
    val pageUrl: String,
    val requestUrl: String,
    val qrPayload: String,
    private val stopAction: () -> Unit
) {
    fun stop() = stopAction()
}

internal object MobileDeployRequestServer {
    fun createRequestData(
        contractName: String,
        rpcUrl: String,
        depositLamports: String,
        bytecode: ByteArray,
        bytecodeHash: String,
        manifestJson: String
    ): MobileDeployRequestData {
        require(bytecode.isNotEmpty()) { "bytecode is empty" }
        return MobileDeployRequestData(
            id = UUID.randomUUID().toString(),
            contractName = contractName,
            rpcUrl = rpcUrl.trim(),
            depositLamports = depositLamports.trim(),
            bytecodeBase64 = Base64.getEncoder().encodeToString(bytecode),
            bytecodeHash = bytecodeHash,
            bytecodeLength = bytecode.size,
            manifestJson = manifestJson.trim().ifEmpty { "{}" },
            expiresAtUnixMillis = Instant.now().toEpochMilli() + DEPLOY_REQUEST_TTL_MILLIS
        )
    }

    fun start(data: MobileDeployRequestData, onResult: (String) -> Unit): MobileDeployServerHandle {
        val server = HttpServer.create(InetSocketAddress("0.0.0.0", 0), 0)
        val stopped = AtomicBoolean(false)
        val executor = Executors.newCachedThreadPool()
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        server.executor = executor
        server.start()

        val port = server.address.port
        val host = localNetworkAddress()
        val requestPath = "/v1/deploy-requests/${data.id}"
        val resultPath = "$requestPath/result"
        val requestUrl = "http://$host:$port$requestPath"
        val resultUrl = "http://$host:$port$resultPath"
        val pageUrl = "http://$host:$port/"
        val qrPayload = deployQrPayload(requestUrl, data.bytecodeHash, data.expiresAtUnixMillis)
        val pageHtml = deployPageHtml(data, requestUrl, resultUrl, qrPayload)
        val requestJson = deployRequestJson(data, requestUrl, resultUrl)

        server.createContext("/") { exchange ->
            handleRequest(
                exchange = exchange,
                data = data,
                requestPath = requestPath,
                resultPath = resultPath,
                requestJson = requestJson,
                pageHtml = pageHtml,
                onResult = onResult,
                stop = { stopServer(server, executor, scheduler, stopped) }
            )
        }

        scheduler.schedule({
            stopServer(server, executor, scheduler, stopped)
        }, DEPLOY_REQUEST_TTL_MILLIS + 30_000L, TimeUnit.MILLISECONDS)

        return MobileDeployServerHandle(pageUrl, requestUrl, qrPayload) {
            stopServer(server, executor, scheduler, stopped)
        }
    }

    private fun handleRequest(
        exchange: HttpExchange,
        data: MobileDeployRequestData,
        requestPath: String,
        resultPath: String,
        requestJson: String,
        pageHtml: String,
        onResult: (String) -> Unit,
        stop: () -> Unit
    ) {
        try {
            addCorsHeaders(exchange)
            if (exchange.requestMethod.equals("OPTIONS", ignoreCase = true)) {
                sendText(exchange, 204, "text/plain; charset=utf-8", "")
                return
            }
            if (Instant.now().toEpochMilli() > data.expiresAtUnixMillis) {
                sendText(exchange, 410, "application/json; charset=utf-8", """{"error":"deploy request expired"}""")
                return
            }

            val path = exchange.requestURI.path
            if (path == "/" && exchange.requestMethod.equals("GET", ignoreCase = true)) {
                sendText(exchange, 200, "text/html; charset=utf-8", pageHtml)
                return
            }
            if (path == requestPath && exchange.requestMethod.equals("GET", ignoreCase = true)) {
                sendText(exchange, 200, "application/json; charset=utf-8", requestJson)
                return
            }
            if (path == resultPath && exchange.requestMethod.equals("POST", ignoreCase = true)) {
                val body = readBodyLimited(exchange, MAX_RESULT_BODY_BYTES)
                val message = formatDeployResultMessage(body)
                sendText(exchange, 200, "application/json; charset=utf-8", """{"ok":true}""")
                onResult(message)
                Thread { Thread.sleep(1000); stop() }.start()
                return
            }
            sendText(exchange, 404, "application/json; charset=utf-8", """{"error":"not found"}""")
        } catch (error: Throwable) {
            sendText(exchange, 500, "application/json; charset=utf-8", """{"error":${jsonString(error.message ?: error.toString())}}""")
        }
    }

    private fun deployPageHtml(
        data: MobileDeployRequestData,
        requestUrl: String,
        resultUrl: String,
        qrPayload: String
    ): String {
        val qrSvg = qrSvg(qrPayload)
        return """
            |<!doctype html>
            |<html>
            |<head>
            |  <meta charset="utf-8">
            |  <meta name="viewport" content="width=device-width, initial-scale=1">
            |  <title>SVM Mobile Deploy</title>
            |  <style>
            |    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background: #f7f7f5; color: #08090b; }
            |    main { max-width: 720px; margin: 0 auto; padding: 28px; }
            |    .panel { background: white; border: 1px solid #e7e8eb; border-radius: 18px; padding: 22px; box-shadow: 0 14px 30px rgba(0,0,0,.08); }
            |    .qr { display: flex; justify-content: center; padding: 18px; }
            |    code { word-break: break-all; }
            |    .row { margin: 12px 0; color: #676a73; }
            |    .label { color: #08090b; font-weight: 700; }
            |  </style>
            |</head>
            |<body>
            |<main>
            |  <section class="panel">
            |    <h1>SVM Mobile Deploy</h1>
            |    <p>Open the wallet scanner and scan this QR code.</p>
            |    <div class="qr">$qrSvg</div>
            |    <p class="row"><span class="label">Contract:</span> ${html(data.contractName)}</p>
            |    <p class="row"><span class="label">Bytecode:</span> ${data.bytecodeLength} bytes</p>
            |    <p class="row"><span class="label">Hash:</span> <code>${html(data.bytecodeHash)}</code></p>
            |    <p class="row"><span class="label">Request:</span> <code>${html(requestUrl)}</code></p>
            |    <p class="row"><span class="label">Result:</span> <code>${html(resultUrl)}</code></p>
            |  </section>
            |</main>
            |</body>
            |</html>
        """.trimMargin()
    }

    private fun deployRequestJson(data: MobileDeployRequestData, requestUrl: String, resultUrl: String): String {
        return """
            |{
            |  "id": ${jsonString(data.id)},
            |  "type": "svm_deploy_request",
            |  "version": 1,
            |  "request_url": ${jsonString(requestUrl)},
            |  "result_url": ${jsonString(resultUrl)},
            |  "rpc_url": ${jsonString(data.rpcUrl)},
            |  "chain_id": "solana_golang-local",
            |  "contract_name": ${jsonString(data.contractName)},
            |  "bytecode_base64": ${jsonString(data.bytecodeBase64)},
            |  "bytecode_hash": ${jsonString(data.bytecodeHash)},
            |  "bytecode_length": ${data.bytecodeLength},
            |  "deposit_lamports": ${jsonString(data.depositLamports)},
            |  "expires_at_unix_milli": ${data.expiresAtUnixMillis},
            |  "manifest_json": ${jsonString(data.manifestJson)}
            |}
        """.trimMargin()
    }

    private fun deployQrPayload(requestUrl: String, bytecodeHash: String, expiresAtUnixMillis: Long): String {
        return """{"type":"svm_deploy_request","version":1,"request_url":${jsonString(requestUrl)},"bytecode_hash":${jsonString(bytecodeHash)},"expires_at_unix_milli":$expiresAtUnixMillis}"""
    }

    private fun qrSvg(payload: String): String {
        val qrCode = QrCode.encodeText(payload, QrCode.Ecc.MEDIUM)
        val border = 4
        val viewSize = qrCode.size + border * 2
        return buildString {
            append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $viewSize $viewSize" width="280" height="280" shape-rendering="crispEdges">""")
            append("""<rect width="100%" height="100%" fill="#fff"/>""")
            for (y in 0 until qrCode.size) {
                for (x in 0 until qrCode.size) {
                    if (qrCode.getModule(x, y)) {
                        append("""<rect x="${x + border}" y="${y + border}" width="1" height="1" fill="#101114"/>""")
                    }
                }
            }
            append("</svg>")
        }
    }

    private fun formatDeployResultMessage(body: String): String {
        val status = findJsonString(body, "status") ?: "unknown"
        val signature = findJsonString(body, "signature")
        val programAddress = findJsonString(body, "program_address")
        val error = findJsonString(body, "error") ?: findJsonString(body, "reason")
        if (status == "submitted") {
            return listOf(
                "Mobile wallet deployment submitted.",
                "Program: ${programAddress ?: "--"}",
                "Signature: ${signature ?: "--"}"
            ).joinToString("\n")
        }
        return "Mobile wallet deployment result: $status${error?.let { "\n$it" } ?: ""}"
    }

    private fun findJsonString(body: String, key: String): String? {
        val regex = Regex(""""${Regex.escape(key)}"\s*:\s*"([^"]*)"""")
        return regex.find(body)?.groupValues?.getOrNull(1)
    }

    private fun addCorsHeaders(exchange: HttpExchange) {
        exchange.responseHeaders.add("Access-Control-Allow-Origin", "*")
        exchange.responseHeaders.add("Access-Control-Allow-Methods", "GET,POST,OPTIONS")
        exchange.responseHeaders.add("Access-Control-Allow-Headers", "Content-Type")
        exchange.responseHeaders.add("Cache-Control", "no-store")
    }

    private fun readBodyLimited(exchange: HttpExchange, maxBytes: Int): String {
        val bytes = exchange.requestBody.use { input ->
            val buffer = ByteArray(maxBytes + 1)
            val count = input.readNBytes(buffer, 0, buffer.size)
            if (count > maxBytes) {
                error("request body too large")
            }
            buffer.copyOf(count)
        }
        return bytes.toString(StandardCharsets.UTF_8)
    }

    private fun sendText(exchange: HttpExchange, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.set("Content-Type", contentType)
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { output -> output.write(bytes) }
    }

    private fun stopServer(
        server: HttpServer,
        executor: java.util.concurrent.ExecutorService,
        scheduler: ScheduledExecutorService,
        stopped: AtomicBoolean
    ) {
        if (!stopped.compareAndSet(false, true)) {
            return
        }
        server.stop(0)
        executor.shutdownNow()
        scheduler.shutdownNow()
    }

    private fun localNetworkAddress(): String {
        val candidates = Collections.list(NetworkInterface.getNetworkInterfaces())
            .filter { networkInterface -> runCatching { networkInterface.isUp && !networkInterface.isLoopback }.getOrDefault(false) }
            .flatMap { networkInterface -> Collections.list(networkInterface.inetAddresses) }
            .filterIsInstance<Inet4Address>()
            .filter { address -> !address.isLoopbackAddress }
        return candidates.firstOrNull { it.isSiteLocalAddress }?.hostAddress
            ?: candidates.firstOrNull()?.hostAddress
            ?: "127.0.0.1"
    }

    private fun jsonString(value: String): String {
        return buildString(value.length + 2) {
            append('"')
            value.forEach { char ->
                when (char) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(char)
                }
            }
            append('"')
        }
    }

    private fun html(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}

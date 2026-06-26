package studio.svm.idea

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.openapi.project.Project
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText

object SvmStudioUtil {
    private const val DEFAULT_COMPUTE_LIMIT = 200000
    private val DEFAULT_CHAIN_ROOT: Path = Paths.get("F:\\workSpace2029\\solana_golang")

    private val syscallsByAlias = mapOf(
        "log" to SyscallInfo(1, "log"),
        "sol_log" to SyscallInfo(1, "log"),
        "sha256" to SyscallInfo(2, "sha256"),
        "sol_sha256" to SyscallInfo(2, "sha256"),
        "set_return_data" to SyscallInfo(3, "set_return_data"),
        "sol_set_return_data" to SyscallInfo(3, "set_return_data"),
        "get_return_data" to SyscallInfo(4, "get_return_data"),
        "sol_get_return_data" to SyscallInfo(4, "get_return_data"),
        "get_clock" to SyscallInfo(5, "get_clock"),
        "sol_get_clock" to SyscallInfo(5, "get_clock"),
        "get_rent" to SyscallInfo(6, "get_rent"),
        "sol_get_rent" to SyscallInfo(6, "get_rent"),
        "create_program_address" to SyscallInfo(7, "create_program_address"),
        "sol_create_program_address" to SyscallInfo(7, "create_program_address"),
        "invoke" to SyscallInfo(8, "invoke"),
        "sol_invoke" to SyscallInfo(8, "invoke"),
        "invoke_signed" to SyscallInfo(9, "invoke_signed"),
        "sol_invoke_signed" to SyscallInfo(9, "invoke_signed"),
        "verify_schnorr" to SyscallInfo(10, "verify_schnorr"),
        "zk_verify_schnorr" to SyscallInfo(10, "verify_schnorr"),
        "get_account_data" to SyscallInfo(11, "get_account_data"),
        "sol_get_account_data" to SyscallInfo(11, "get_account_data"),
        "set_account_data" to SyscallInfo(12, "set_account_data"),
        "sol_set_account_data" to SyscallInfo(12, "set_account_data"),
        "privacy_execute" to SyscallInfo(10001, "privacy_execute"),
        "sol_privacy_execute" to SyscallInfo(10001, "privacy_execute"),
        "stake_pool_execute" to SyscallInfo(10002, "stake_pool_execute"),
        "sol_stake_pool_execute" to SyscallInfo(10002, "stake_pool_execute"),
        "asset_execute" to SyscallInfo(10003, "asset_execute"),
        "sol_asset_execute" to SyscallInfo(10003, "asset_execute")
    )

    fun buildContract(project: Project, sourcePath: Path, outputPath: Path): String {
        val chainRoot = resolveChainRoot(project)
        val compilerMain = chainRoot.resolve("cmd").resolve("svmasm").resolve("main.go")
        require(compilerMain.isRegularFile()) { "svmasm compiler not found under $chainRoot" }
        Files.createDirectories(outputPath.parent)

        // 功能目的：复用链项目编译器；实现原因：插件只做开发入口，避免复制字节码编码逻辑。
        val commandLine = GeneralCommandLine("go")
            .withParameters("run", "./cmd/svmasm", sourcePath.toString(), outputPath.toString())
            .withWorkDirectory(chainRoot.toFile())
            .withCharset(StandardCharsets.UTF_8)
        val output = CapturingProcessHandler(commandLine).runProcess(120000)
        if (output.exitCode != 0) {
            val detail = listOf(output.stderr.trim(), output.stdout.trim())
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            error("svmasm failed with exit code ${output.exitCode}\n$detail")
        }
        return output.stdout.trim()
    }

    fun deployContract(
        project: Project,
        bytecodePath: Path,
        rpcUrl: String,
        payerKeyPath: Path,
        programKeyPath: Path,
        depositLamports: String
    ): String {
        val chainRoot = resolveChainRoot(project)
        val walletMain = chainRoot.resolve("cmd").resolve("wallet").resolve("main.go")
        require(walletMain.isRegularFile()) { "wallet command not found under $chainRoot" }
        require(bytecodePath.isRegularFile()) { "bytecode file not found: $bytecodePath" }

        // 功能目的：通过本地钱包命令签名部署；实现原因：私钥只留在本机，不进入 RPC 节点。
        val commandLine = GeneralCommandLine("go")
            .withParameters(
                "run",
                "./cmd/wallet",
                "deploy-contract",
                "-rpc",
                rpcUrl.trim(),
                "-payer-key",
                payerKeyPath.toString(),
                "-program-key",
                programKeyPath.toString(),
                "-bytecode",
                bytecodePath.toString(),
                "-deposit-lamports",
                depositLamports.trim()
            )
            .withWorkDirectory(chainRoot.toFile())
            .withCharset(StandardCharsets.UTF_8)
        val output = CapturingProcessHandler(commandLine).runProcess(180000)
        if (output.exitCode != 0) {
            val detail = listOf(output.stderr.trim(), output.stdout.trim())
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            error("wallet deploy-contract failed with exit code ${output.exitCode}\n$detail")
        }
        return output.stdout.trim()
    }

    fun generateManifest(sourcePath: Path, source: String): String {
        val syscalls = parseUsedSyscalls(source)
        val requiredSyscalls = if (syscalls.isEmpty()) {
            "[]"
        } else {
            syscalls.joinToString(prefix = "[\n", postfix = "\n  ]", separator = ",\n") { "    \"${escapeJson(it)}\"" }
        }
        return """
            |{
            |  "name": "${escapeJson(sourcePath.nameWithoutExtension)}",
            |  "version": "0.1.0",
            |  "compute_unit_limit": $DEFAULT_COMPUTE_LIMIT,
            |  "required_syscalls": $requiredSyscalls,
            |  "upgrade_authority": "",
            |  "description": "Generated by SVM Studio."
            |}
            |
        """.trimMargin()
    }

    fun inspectBytecode(data: ByteArray): Map<String, String> {
        require(data.size >= 10 && data.copyOfRange(0, 4).toString(StandardCharsets.UTF_8) == "SVM1") {
            "invalid SVM bytecode header"
        }
        val version = readUInt16(data, 4)
        val maybeLegacyLength = readUInt32(data, 6)
        if (maybeLegacyLength > 0 && data.size.toLong() == 10L + maybeLegacyLength) {
            return linkedMapOf(
                "version" to version.toString(),
                "format" to "legacy",
                "code_length" to maybeLegacyLength.toString(),
                "sha256" to sha256Hex(data)
            )
        }
        val format = readUInt16(data, 6)
        return when (format) {
            1 -> inspectRegisterBytecode(version, data)
            2 -> inspectManifestBytecode(version, data)
            else -> error("unsupported SVM bytecode format $format")
        }
    }

    private fun resolveChainRoot(project: Project): Path {
        val fromEnvironment = System.getenv("SVM_CHAIN_HOME")?.trim()
        if (!fromEnvironment.isNullOrEmpty()) {
            return Paths.get(fromEnvironment)
        }
        project.basePath?.let { basePath ->
            findChainRoot(Paths.get(basePath))?.let { return it }
        }
        if (DEFAULT_CHAIN_ROOT.exists()) {
            return DEFAULT_CHAIN_ROOT
        }
        error("cannot resolve solana_golang path; set SVM_CHAIN_HOME")
    }

    private fun findChainRoot(startPath: Path): Path? {
        var current: Path? = startPath
        while (current != null) {
            val goMod = current.resolve("go.mod")
            val compilerMain = current.resolve("cmd").resolve("svmasm").resolve("main.go")
            if (goMod.isRegularFile() && compilerMain.isRegularFile()) {
                val goModText = goMod.readText(StandardCharsets.UTF_8)
                if (Regex("""module\s+solana_golang\b""").containsMatchIn(goModText)) {
                    return current
                }
            }
            current = current.parent
        }
        return null
    }

    private fun parseUsedSyscalls(source: String): List<String> {
        val used = sortedSetOf<String>()
        source.lineSequence()
            .map { it.substringBefore("#").trim() }
            .forEach { line ->
                val words = line.split(Regex("""\s+"""))
                if (words.size < 2 || words[0].lowercase() != "syscall") {
                    return@forEach
                }
                syscallsByAlias[words[1].lowercase()]?.let { used.add(it.name) }
            }
        return used.toList()
    }

    private fun inspectRegisterBytecode(version: Int, data: ByteArray): Map<String, String> {
        require(data.size >= 48) { "register bytecode too short" }
        return linkedMapOf(
            "version" to version.toString(),
            "format" to "register",
            "code_length" to readUInt32(data, 8).toString(),
            "readonly_length" to readUInt32(data, 12).toString(),
            "sha256" to sha256Hex(data)
        )
    }

    private fun inspectManifestBytecode(version: Int, data: ByteArray): Map<String, String> {
        require(data.size >= 94) { "manifest bytecode too short" }
        val syscallCount = readUInt16(data, 52)
        val syscallEnd = 62 + syscallCount * 4
        require(data.size >= syscallEnd) { "manifest syscall table truncated" }
        val syscalls = (0 until syscallCount).joinToString(", ") { index ->
            syscallNameById(readUInt32(data, 62 + index * 4))
        }
        return linkedMapOf(
            "version" to version.toString(),
            "format" to "manifest",
            "executable_format" to if (readUInt16(data, 8) == 1) "register" else "legacy",
            "compute_unit_limit" to readUInt64(data, 12).toString(),
            "upgrade_authority_hex" to data.copyOfRange(20, 52).joinToString("") { "%02x".format(it.toInt() and 0xff) },
            "required_syscalls" to syscalls,
            "code_length" to readUInt32(data, 54).toString(),
            "readonly_length" to readUInt32(data, 58).toString(),
            "sha256" to sha256Hex(data)
        )
    }

    private fun syscallNameById(id: Long): String {
        return syscallsByAlias.values.firstOrNull { it.id.toLong() == id }?.name ?: "unknown($id)"
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int {
        require(data.size >= offset + 2) { "bytecode truncated at offset $offset" }
        return ByteBuffer.wrap(data, offset, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xffff
    }

    private fun readUInt32(data: ByteArray, offset: Int): Long {
        require(data.size >= offset + 4) { "bytecode truncated at offset $offset" }
        return ByteBuffer.wrap(data, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
    }

    private fun readUInt64(data: ByteArray, offset: Int): Long {
        require(data.size >= offset + 8) { "bytecode truncated at offset $offset" }
        return ByteBuffer.wrap(data, offset, 8).order(ByteOrder.LITTLE_ENDIAN).long
    }

    private fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun escapeJson(value: String): String {
        return buildString(value.length) {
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
        }
    }
}

private data class SyscallInfo(val id: Int, val name: String)

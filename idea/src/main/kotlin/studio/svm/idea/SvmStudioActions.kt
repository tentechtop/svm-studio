package studio.svm.idea

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import java.security.MessageDigest
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText

class BuildContractAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = activeFile(event, "svmasm") ?: return
        FileDocumentManager.getInstance().saveAllDocuments()

        val sourcePath = Paths.get(file.path)
        val outputPath = outputDirectory(project, sourcePath).resolve("${sourcePath.nameWithoutExtension}.svmbin")
        runBackground(project, "SVM build contract") {
            SvmStudioUtil.buildContract(project, sourcePath, outputPath)
            "Build completed: $outputPath"
        }
    }
}

class CheckContractAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = activeFile(event, "svmasm") ?: return
        FileDocumentManager.getInstance().saveAllDocuments()

        val sourcePath = Paths.get(file.path)
        runBackground(project, "SVM check contract") {
            val tempFile = Files.createTempFile("svm-check-", ".svmbin")
            try {
                SvmStudioUtil.buildContract(project, sourcePath, tempFile)
                "Check passed"
            } finally {
                Files.deleteIfExists(tempFile)
            }
        }
    }
}

class GenerateManifestAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = activeFile(event, "svmasm") ?: return
        FileDocumentManager.getInstance().saveAllDocuments()

        runBackground(project, "SVM generate manifest") {
            val sourcePath = Paths.get(file.path)
            val manifestPath = sourcePath.parent.resolve("${sourcePath.nameWithoutExtension}.svm.json")
            val source = sourcePath.readText(StandardCharsets.UTF_8)
            manifestPath.writeText(SvmStudioUtil.generateManifest(sourcePath, source), StandardCharsets.UTF_8)
            VfsUtil.markDirtyAndRefresh(false, false, false, manifestPath.toFile())
            "Manifest generated: $manifestPath"
        }
    }
}

class InspectBytecodeAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = activeFile(event, "svmbin") ?: return

        runBackground(project, "SVM inspect bytecode") {
            val bytecodePath = Paths.get(file.path)
            val inspection = SvmStudioUtil.inspectBytecode(bytecodePath.readBytes())
            inspection.entries.joinToString(separator = "\n") { "${it.key}: ${it.value}" }
        }
    }
}

class DeployContractAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = activeFile(event, "svmbin") ?: return

        val deployOptions = promptDeployOptions(project, file.name) ?: return

        runBackground(project, "SVM deploy contract") {
            SvmStudioUtil.deployContract(
                project,
                Paths.get(file.path),
                deployOptions.rpcUrl,
                deployOptions.payerKeyPath,
                deployOptions.programKeyPath,
                deployOptions.depositLamports
            )
        }
    }
}

class BuildAndDeployContractAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = activeFile(event, "svmasm") ?: return
        FileDocumentManager.getInstance().saveAllDocuments()

        val sourcePath = Paths.get(file.path)
        val outputPath = outputDirectory(project, sourcePath).resolve("${sourcePath.nameWithoutExtension}.svmbin")
        val deployOptions = promptDeployOptions(project, file.name) ?: return

        runBackground(project, "SVM build and deploy contract") {
            val buildMessage = SvmStudioUtil.buildContract(project, sourcePath, outputPath)
            val deployMessage = SvmStudioUtil.deployContract(
                project,
                outputPath,
                deployOptions.rpcUrl,
                deployOptions.payerKeyPath,
                deployOptions.programKeyPath,
                deployOptions.depositLamports
            )
            listOf(buildMessage, deployMessage).filter { it.isNotBlank() }.joinToString("\n")
        }
    }
}

class BuildMobileDeployRequestAction : AnAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val file = activeFile(event, "svmasm") ?: return
        FileDocumentManager.getInstance().saveAllDocuments()

        val sourcePath = Paths.get(file.path)
        val outputPath = outputDirectory(project, sourcePath).resolve("${sourcePath.nameWithoutExtension}.svmbin")
        val deployOptions = promptMobileDeployOptions(project, file.name) ?: return

        runBackground(project, "SVM mobile deploy request") {
            val buildMessage = SvmStudioUtil.buildContract(project, sourcePath, outputPath)
            val bytecode = Files.readAllBytes(outputPath)
            val manifestPath = sourcePath.parent.resolve("${sourcePath.nameWithoutExtension}.svm.json")
            val manifestJson = if (Files.isRegularFile(manifestPath)) {
                manifestPath.readText(StandardCharsets.UTF_8)
            } else {
                "{}"
            }
            val requestData = MobileDeployRequestServer.createRequestData(
                contractName = manifestContractName(manifestJson, sourcePath.nameWithoutExtension),
                rpcUrl = deployOptions.rpcUrl,
                depositLamports = deployOptions.depositLamports,
                bytecode = bytecode,
                bytecodeHash = sha256Hex(bytecode),
                manifestJson = manifestJson
            )
            val serverHandle = MobileDeployRequestServer.start(requestData) { resultMessage ->
                ApplicationManager.getApplication().invokeLater {
                    notify(project, "SVM Studio", resultMessage, NotificationType.INFORMATION)
                }
            }
            ApplicationManager.getApplication().invokeLater {
                BrowserUtil.browse(serverHandle.pageUrl)
            }
            listOf(
                buildMessage,
                "Mobile deploy request is ready.",
                "Open page: ${serverHandle.pageUrl}",
                "Request URL: ${serverHandle.requestUrl}"
            ).filter { it.isNotBlank() }.joinToString("\n")
        }
    }
}

private fun activeFile(event: AnActionEvent, expectedExtension: String): VirtualFile? {
    val project = event.project ?: return null
    val file = event.getData(CommonDataKeys.VIRTUAL_FILE)
    if (file == null || file.extension?.lowercase() != expectedExtension) {
        notify(project, "SVM Studio", "Open a .$expectedExtension file first.", NotificationType.WARNING)
        return null
    }
    return file
}

private fun prompt(project: Project, title: String, initialValue: String): String? {
    val value = Messages.showInputDialog(project, title, "SVM Studio", Messages.getQuestionIcon(), initialValue, null)
    if (value == null) {
        return null
    }
    if (value.trim().isEmpty()) {
        notify(project, "SVM Studio", "$title is required.", NotificationType.WARNING)
        return null
    }
    return value
}

private fun promptDeployOptions(project: Project, targetName: String): DeployOptions? {
    val rpcUrl = prompt(project, "RPC URL", "http://127.0.0.1:8899") ?: return null
    val payerKey = prompt(project, "Payer keystore path", "") ?: return null
    val programKey = prompt(project, "Program keystore path", "") ?: return null
    val depositLamports = prompt(project, "Extra deployment deposit lamports", "0") ?: return null
    if (!Regex("""\d+""").matches(depositLamports.trim())) {
        notify(project, "SVM Studio", "Deposit lamports must be a non-negative integer.", NotificationType.WARNING)
        return null
    }
    val confirmation = Messages.showYesNoDialog(
        project,
        "Deploy $targetName to $rpcUrl?\n\nPrivate keys stay local; only the signed transaction is sent to RPC.",
        "Deploy SVM Contract",
        Messages.getWarningIcon()
    )
    if (confirmation != Messages.YES) {
        return null
    }
    return DeployOptions(
        rpcUrl = rpcUrl.trim(),
        payerKeyPath = Paths.get(payerKey.trim()),
        programKeyPath = Paths.get(programKey.trim()),
        depositLamports = depositLamports.trim()
    )
}

private fun promptMobileDeployOptions(project: Project, targetName: String): MobileDeployOptions? {
    val rpcUrl = prompt(project, "Public RPC URL", "http://101.35.87.31:8899") ?: return null
    val depositLamports = prompt(project, "Extra deployment deposit lamports", "0") ?: return null
    if (!Regex("""\d+""").matches(depositLamports.trim())) {
        notify(project, "SVM Studio", "Deposit lamports must be a non-negative integer.", NotificationType.WARNING)
        return null
    }
    val confirmation = Messages.showYesNoDialog(
        project,
        "Create a mobile wallet deployment request for $targetName?\n\nThe IDE will host bytecode temporarily. The wallet verifies hash, signs locally, and sends the signed transaction to RPC.",
        "Mobile Wallet Deploy",
        Messages.getWarningIcon()
    )
    if (confirmation != Messages.YES) {
        return null
    }
    return MobileDeployOptions(
        rpcUrl = rpcUrl.trim(),
        depositLamports = depositLamports.trim()
    )
}

private fun outputDirectory(project: Project, sourcePath: Path): Path {
    val basePath = project.basePath?.let { Paths.get(it) } ?: sourcePath.parent
    return basePath.resolve("dist")
}

private fun runBackground(project: Project, title: String, action: () -> String) {
    ProgressManager.getInstance().run(object : Task.Backgroundable(project, title, false) {
        override fun run(indicator: ProgressIndicator) {
            try {
                // 功能目的：后台执行外部编译；实现原因：避免阻塞 IDEA UI 线程。
                val message = action()
                ApplicationManager.getApplication().invokeLater {
                    notify(project, "SVM Studio", message, NotificationType.INFORMATION)
                }
            } catch (error: Throwable) {
                ApplicationManager.getApplication().invokeLater {
                    notify(project, "SVM Studio", error.message ?: error.toString(), NotificationType.ERROR)
                }
            }
        }
    })
}

private fun notify(project: Project, title: String, content: String, type: NotificationType) {
    NotificationGroupManager.getInstance()
        .getNotificationGroup("SVM Studio")
        .createNotification(title, content, type)
        .notify(project)
}

private fun sha256Hex(data: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(data)
    return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

private fun manifestContractName(manifestJson: String, fallback: String): String {
    val match = Regex(""""name"\s*:\s*"([^"]+)"""").find(manifestJson)
    return match?.groupValues?.getOrNull(1)?.trim()?.ifEmpty { fallback } ?: fallback
}

private data class DeployOptions(
    val rpcUrl: String,
    val payerKeyPath: Path,
    val programKeyPath: Path,
    val depositLamports: String
)

private data class MobileDeployOptions(
    val rpcUrl: String,
    val depositLamports: String
)

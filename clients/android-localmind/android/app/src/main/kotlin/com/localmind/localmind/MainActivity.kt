package com.localmind.localmind

import android.app.Activity
import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.documentfile.provider.DocumentFile
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val secureChannel = "com.localmind.localmind/secure_screen"
    private val screenChannel = "com.localmind.localmind/screen_agent"
    private val workspaceChannel = "com.localmind.localmind/workspace"
    private val terminalChannel = "com.localmind.localmind/terminal"
    private val githubChannel = "com.localmind.localmind/github"
    private val workspaceRequestCode = 44001
    private var workspacePickerResult: MethodChannel.Result? = null
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var terminalProcess: Process? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, secureChannel)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "enableSecure" -> {
                        applySecure(true)
                        result.success(null)
                    }
                    "disableSecure" -> {
                        applySecure(false)
                        result.success(null)
                    }
                    "openSecuritySettings" -> {
                        try {
                            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                            result.success(null)
                        } catch (error: ActivityNotFoundException) {
                            result.error("no_settings_activity", error.message, null)
                        }
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, screenChannel)
            .setMethodCallHandler { call, result ->
                val service = OfflineScreenAccessibilityService.instance
                when (call.method) {
                    "isEnabled" -> result.success(
                        service != null && OfflineScreenAccessibilityService.isEnabled(this)
                    )
                    "openSettings" -> {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        result.success(null)
                    }
                    "hasPassword" -> result.success(
                        service?.containsPasswordField() ?: false
                    )
                    "capture" -> {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            result.error("unsupported", "Android 12+ is required", null)
                        } else if (service == null) {
                            result.error("disabled", "Accessibility service is disabled", null)
                        } else {
                            service.captureScreen(result)
                        }
                    }
                    "tap" -> {
                        val x = call.argument<Double>("x") ?: -1.0
                        val y = call.argument<Double>("y") ?: -1.0
                        result.success(service?.tap(x, y) ?: false)
                    }
                    "swipe" -> {
                        val x1 = call.argument<Double>("x1") ?: -1.0
                        val y1 = call.argument<Double>("y1") ?: -1.0
                        val x2 = call.argument<Double>("x2") ?: -1.0
                        val y2 = call.argument<Double>("y2") ?: -1.0
                        result.success(service?.swipe(x1, y1, x2, y2) ?: false)
                    }
                    "back" -> result.success(
                        service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
                    )
                    "home" -> result.success(
                        service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false
                    )
                    "type" -> {
                        val text = call.argument<String>("text")
                        result.success(if (text == null) false else service?.typeText(text) ?: false)
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, workspaceChannel)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "pickWorkspace" -> {
                        workspacePickerResult = result
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                            addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                    or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                    or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                            )
                        }
                        startActivityForResult(intent, workspaceRequestCode)
                    }
                    "getWorkspace" -> result.success(workspaceUri())
                    "clearWorkspace" -> {
                        workspaceUri()?.let { uriString ->
                            try {
                                val uri = Uri.parse(uriString)
                                contentResolver.releasePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                )
                            } catch (_: Throwable) {
                            }
                        }
                        getSharedPreferences("jarvis_workspace", Context.MODE_PRIVATE)
                            .edit()
                            .remove("workspace_uri")
                            .apply()
                        result.success(null)
                    }
                    "listFiles" -> {
                        try {
                            result.success(listWorkspaceFiles())
                        } catch (error: Throwable) {
                            result.error("workspace", error.message, null)
                        }
                    }
                    "readFile" -> {
                        val path = call.argument<String>("path")
                        try {
                            result.success(readWorkspaceFile(path))
                        } catch (error: Throwable) {
                            result.error("workspace", error.message, null)
                        }
                    }
                    "writeFile" -> {
                        val path = call.argument<String>("path")
                        val content = call.argument<String>("content")
                        try {
                            result.success(writeWorkspaceFile(path, content))
                        } catch (error: Throwable) {
                            result.error("workspace", error.message, null)
                        }
                    }
                    "deleteFile" -> {
                        val path = call.argument<String>("path")
                        try {
                            result.success(deleteWorkspaceFile(path))
                        } catch (error: Throwable) {
                            result.error("workspace", error.message, null)
                        }
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, terminalChannel)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "execute" -> {
                        val command = call.argument<String>("command")
                        if (command.isNullOrBlank()) {
                            result.success(
                                mapOf<String, Any>(
                                    "ok" to false,
                                    "exitCode" to -1,
                                    "output" to "الأمر فارغ.",
                                )
                            )
                        } else {
                            executor.execute {
                                val response = executeInTerminal(command)
                                runOnUiThread { result.success(response) }
                            }
                        }
                    }
                    "stop" -> {
                        terminalProcess?.destroyForcibly()
                        terminalProcess = null
                        result.success(true)
                    }
                    "reset" -> {
                        try {
                            terminalDirectory().listFiles()?.forEach { child ->
                                if (child.isDirectory) child.deleteRecursively() else child.delete()
                            }
                            result.success(true)
                        } catch (error: Throwable) {
                            result.error("terminal", error.message, null)
                        }
                    }
                    "getDirectory" -> result.success(terminalDirectory().absolutePath)
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, githubChannel)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "clone" -> {
                        val repo = call.argument<String>("repo")
                        val token = call.argument<String>("token")
                        executor.execute {
                            val response = try {
                                cloneGitHubRepository(repo, token)
                            } catch (error: Throwable) {
                                mapOf<String, Any>(
                                    "ok" to false,
                                    "path" to "",
                                    "message" to (error.message ?: "تعذر استنساخ المستودع."),
                                )
                            }
                            runOnUiThread { result.success(response) }
                        }
                    }
                    "listRepos" -> {
                        try {
                            result.success(listGitHubRepositories())
                        } catch (error: Throwable) {
                            result.error("github", error.message, null)
                        }
                    }
                    "listFiles" -> {
                        val repo = call.argument<String>("repo")
                        try {
                            result.success(listGitHubFiles(repo))
                        } catch (error: Throwable) {
                            result.error("github", error.message, null)
                        }
                    }
                    "readFile" -> {
                        val repo = call.argument<String>("repo")
                        val path = call.argument<String>("path")
                        try {
                            result.success(readGitHubFile(repo, path))
                        } catch (error: Throwable) {
                            result.error("github", error.message, null)
                        }
                    }
                    "writeFile" -> {
                        val repo = call.argument<String>("repo")
                        val path = call.argument<String>("path")
                        val content = call.argument<String>("content")
                        try {
                            result.success(writeGitHubFile(repo, path, content))
                        } catch (error: Throwable) {
                            result.error("github", error.message, null)
                        }
                    }
                    "deleteFile" -> {
                        val repo = call.argument<String>("repo")
                        val path = call.argument<String>("path")
                        try {
                            result.success(deleteGitHubFile(repo, path))
                        } catch (error: Throwable) {
                            result.error("github", error.message, null)
                        }
                    }
                    "status" -> {
                        val repo = call.argument<String>("repo")
                        try {
                            result.success(gitHubStatus(repo))
                        } catch (error: Throwable) {
                            result.error("github", error.message, null)
                        }
                    }
                    "deleteRepo" -> {
                        val repo = call.argument<String>("repo")
                        try {
                            result.success(deleteGitHubRepository(repo))
                        } catch (error: Throwable) {
                            result.error("github", error.message, null)
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != workspaceRequestCode) return
        val pending = workspacePickerResult
        workspacePickerResult = null
        if (resultCode != Activity.RESULT_OK || data?.data == null) {
            pending?.success(null)
            return
        }
        val uri = data.data!!
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Throwable) {
        }
        getSharedPreferences("jarvis_workspace", Context.MODE_PRIVATE)
            .edit()
            .putString("workspace_uri", uri.toString())
            .apply()
        pending?.success(uri.toString())
    }

    private fun workspaceUri(): String? =
        getSharedPreferences("jarvis_workspace", Context.MODE_PRIVATE)
            .getString("workspace_uri", null)

    private fun workspaceRoot(): DocumentFile {
        val uriString = workspaceUri()
            ?: throw IllegalStateException("لم يتم اختيار مجلد مشروع.")
        val root = DocumentFile.fromTreeUri(this, Uri.parse(uriString))
            ?: throw IllegalStateException("تعذر فتح مجلد المشروع.")
        if (!root.isDirectory) throw IllegalStateException("المورد المختار ليس مجلدًا.")
        return root
    }

    private fun workspaceDocument(relativePath: String, create: Boolean): DocumentFile {
        val safe = relativePath.replace('\\', '/').trim('/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
        if (safe.isEmpty()) throw IllegalArgumentException("مسار الملف غير صالح.")
        var current = workspaceRoot()
        for (index in safe.indices) {
            val name = safe[index]
            val existing = current.listFiles().firstOrNull { it.name == name }
            val last = index == safe.lastIndex
            if (existing != null) {
                current = existing
            } else if (!last && create) {
                current = current.createDirectory(name)
                    ?: throw IllegalStateException("تعذر إنشاء مجلد: $name")
            } else if (last && create) {
                current = current.createFile("text/plain", name)
                    ?: throw IllegalStateException("تعذر إنشاء الملف: $name")
            } else {
                throw IllegalArgumentException("الملف غير موجود: $relativePath")
            }
        }
        return current
    }

    private fun listWorkspaceFiles(): List<String> {
        val result = mutableListOf<String>()
        fun visit(directory: DocumentFile, prefix: String) {
            if (result.size >= 300) return
            directory.listFiles().forEach { child ->
                val name = child.name ?: return@forEach
                val relative = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) visit(child, relative) else result.add(relative)
            }
        }
        visit(workspaceRoot(), "")
        return result
    }

    private fun readWorkspaceFile(path: String?): String {
        if (path.isNullOrBlank()) throw IllegalArgumentException("مسار الملف مطلوب.")
        val document = workspaceDocument(path, false)
        if (!document.isFile) throw IllegalArgumentException("المسار ليس ملفًا.")
        contentResolver.openInputStream(document.uri)?.use { input ->
            val bytes = input.readBytes()
            if (bytes.size > 512 * 1024) throw IllegalStateException("الملف أكبر من 512 كيلوبايت.")
            return bytes.toString(Charsets.UTF_8)
        } ?: throw IllegalStateException("تعذر قراءة الملف.")
    }

    private fun writeWorkspaceFile(path: String?, content: String?): Boolean {
        if (path.isNullOrBlank()) throw IllegalArgumentException("مسار الملف مطلوب.")
        if (content == null) throw IllegalArgumentException("محتوى الملف مطلوب.")
        if (content.length > 512 * 1024) throw IllegalStateException("المحتوى أكبر من 512 كيلوبايت.")
        val document = workspaceDocument(path, true)
        contentResolver.openOutputStream(document.uri, "wt")?.use { output ->
            output.write(content.toByteArray(Charsets.UTF_8))
            output.flush()
            return true
        }
        throw IllegalStateException("تعذر كتابة الملف.")
    }

    private fun deleteWorkspaceFile(path: String?): Boolean {
        if (path.isNullOrBlank()) throw IllegalArgumentException("مسار الملف مطلوب.")
        return workspaceDocument(path, false).delete()
    }

    private fun terminalDirectory(): File {
        val directory = File(filesDir, "jarvis_terminal")
        if (!directory.exists()) directory.mkdirs()
        return directory
    }

    private fun executeInTerminal(command: String): Map<String, Any> {
        val normalized = command.trim()
        val blocked = listOf(
            "sudo ", "su ", "mount ", "umount ",
            "rm -rf /", "rm -rf /*", "reboot", "shutdown", "mkfs", "dd ",
        )
        if (blocked.any { normalized.startsWith(it) }) {
            return mapOf<String, Any>(
                "ok" to false,
                "exitCode" to -1,
                "output" to "تم حظر الأمر داخل صندوق Jarvis للأمان.",
            )
        }
        return try {
            val process = ProcessBuilder("/system/bin/sh", "-c", normalized)
                .directory(terminalDirectory())
                .redirectErrorStream(true)
                .start()
            terminalProcess = process
            val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                reader.readText().take(64 * 1024)
            }
            val exitCode = try {
                process.waitFor()
            } catch (_: Throwable) {
                -1
            }
            terminalProcess = null
            mapOf<String, Any>(
                "ok" to (exitCode == 0),
                "exitCode" to exitCode,
                "output" to output,
            )
        } catch (error: Throwable) {
            terminalProcess = null
            mapOf<String, Any>(
                "ok" to false,
                "exitCode" to -1,
                "output" to "تعذر تشغيل الطرفية: ${error.message}",
            )
        }
    }

    private fun parseGitHubRepository(repo: String?): Pair<String, String> {
        if (repo.isNullOrBlank()) throw IllegalArgumentException("أدخل owner/repo أو رابط GitHub.")
        var value = repo.trim().removeSuffix("/")
        value = when {
            value.startsWith("https://github.com/") ->
                value.substringAfter("https://github.com/")
            value.startsWith("http://github.com/") ->
                value.substringAfter("http://github.com/")
            value.startsWith("git@github.com:") ->
                value.substringAfter("git@github.com:")
            value.contains("://") ->
                throw IllegalArgumentException("يسمح فقط بـ GitHub أو HTTPS.")
            else -> value
        }.removeSuffix(".git")
        val parts = value.trim('/').split("/")
        if (parts.size != 2 || parts.any { it.isBlank() }) {
            throw IllegalArgumentException("الصيغة المطلوبة: owner/repo.")
        }
        return parts[0] to parts[1]
    }

    private fun githubRepositoriesDirectory(): File {
        val directory = File(filesDir, "jarvis_repositories")
        if (!directory.exists()) directory.mkdirs()
        return directory
    }

    private fun githubRepositoryDirectory(repo: String?): File {
        val (owner, name) = parseGitHubRepository(repo)
        val directory = File(githubRepositoriesDirectory(), "$owner/$name")
        directory.parentFile?.mkdirs()
        return directory
    }

    private fun cloneGitHubRepository(repo: String?, token: String?): Map<String, Any> {
        val (owner, name) = parseGitHubRepository(repo)
        val destination = githubRepositoryDirectory(repo)
        val url = "https://github.com/$owner/$name.git"
        val credentials = token?.trim().orEmpty()

        if (File(destination, ".git").exists()) {
            Git.open(destination).use { git ->
                val status = git.status().call()
                if (status.hasUncommittedChanges()) {
                    return mapOf<String, Any>(
                        "ok" to false,
                        "path" to destination.absolutePath,
                        "message" to "المستودع موجود ولديه تعديلات غير ملتزم بها.",
                    )
                }
                val pull = git.pull().apply {
                    if (credentials.isNotEmpty()) {
                        setCredentialsProvider(
                            UsernamePasswordCredentialsProvider("x-access-token", credentials)
                        )
                    }
                }.call()
                return mapOf<String, Any>(
                        "ok" to (pull.isSuccessful),
                    "path" to destination.absolutePath,
                    "message" to "تم تحديث مستودع $owner/$name.",
                )
            }
        }

        val clone = Git.cloneRepository()
            .setURI(url)
            .setDirectory(destination)
            .setCloneAllBranches(false)
        if (credentials.isNotEmpty()) {
            clone.setCredentialsProvider(
                UsernamePasswordCredentialsProvider("x-access-token", credentials)
            )
        }
        clone.call().use {
            return mapOf<String, Any>(
                "ok" to true,
                "path" to destination.absolutePath,
                "message" to "تم استنساخ $owner/$name.",
            )
        }
    }

    private fun listGitHubRepositories(): List<String> {
        val result = mutableListOf<String>()
        githubRepositoriesDirectory().listFiles()?.forEach { owner ->
            if (owner.isDirectory) {
                owner.listFiles()?.forEach { repo ->
                    if (repo.isDirectory && File(repo, ".git").exists()) {
                        result.add("${owner.name}/${repo.name}")
                    }
                }
            }
        }
        return result.sorted()
    }

    private fun githubRelativeFile(repo: String?, path: String?, create: Boolean): File {
        if (path.isNullOrBlank()) throw IllegalArgumentException("مسار الملف مطلوب.")
        val root = githubRepositoryDirectory(repo)
        if (!root.exists()) throw IllegalArgumentException("المستودع غير مستنسخ.")
        val safe = path.replace('\\', '/').trim('/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
        if (safe.isEmpty()) throw IllegalArgumentException("مسار الملف غير صالح.")
        val file = File(root, safe.joinToString("/"))
        val canonicalRoot = root.canonicalFile
        val canonicalFile = file.canonicalFile
        if (canonicalFile != canonicalRoot &&
            !canonicalFile.path.startsWith(canonicalRoot.path + File.separator)
        ) {
            throw IllegalArgumentException("المسار خارج المستودع.")
        }
        if (!create && !file.exists()) throw IllegalArgumentException("الملف غير موجود.")
        if (create) {
            file.parentFile?.mkdirs()
            if (!file.exists()) file.createNewFile()
        }
        return file
    }

    private fun listGitHubFiles(repo: String?): List<String> {
        val root = githubRepositoryDirectory(repo)
        if (!root.exists()) throw IllegalArgumentException("المستودع غير مستنسخ.")
        val result = mutableListOf<String>()
        fun visit(directory: File, prefix: String) {
            if (result.size >= 500) return
            directory.listFiles()?.forEach { child ->
                if (child.name == ".git") return@forEach
                val relative = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                if (child.isDirectory) visit(child, relative) else result.add(relative)
            }
        }
        visit(root, "")
        return result.sorted()
    }

    private fun readGitHubFile(repo: String?, path: String?): String {
        val file = githubRelativeFile(repo, path, false)
        if (!file.isFile) throw IllegalArgumentException("المسار ليس ملفًا.")
        val bytes = file.readBytes()
        if (bytes.size > 1024 * 1024) throw IllegalStateException("الملف أكبر من 1 ميجابايت.")
        return bytes.toString(Charsets.UTF_8)
    }

    private fun writeGitHubFile(repo: String?, path: String?, content: String?): Boolean {
        if (content == null) throw IllegalArgumentException("محتوى الملف مطلوب.")
        if (content.length > 1024 * 1024) throw IllegalStateException("المحتوى أكبر من 1 ميجابايت.")
        val file = githubRelativeFile(repo, path, true)
        file.writeText(content, Charsets.UTF_8)
        return true
    }

    private fun deleteGitHubFile(repo: String?, path: String?): Boolean =
        githubRelativeFile(repo, path, false).delete()

    private fun gitHubStatus(repo: String?): Map<String, Any> {
        val root = githubRepositoryDirectory(repo)
        if (!root.exists()) throw IllegalArgumentException("المستودع غير مستنسخ.")
        Git.open(root).use { git ->
            val status = git.status().call()
            return mapOf<String, Any>(
                "branch" to (git.repository.branch ?: "غير معروف"),
                "modified" to status.modified.sorted(),
                "added" to status.added.sorted(),
                "removed" to status.removed.sorted(),
                "untracked" to status.untracked.sorted(),
                "conflicting" to status.conflicting.sorted(),
            )
        }
    }

    private fun deleteGitHubRepository(repo: String?): Boolean =
        githubRepositoryDirectory(repo).let { it.exists() && it.deleteRecursively() }

    private fun applySecure(enabled: Boolean) {
        runOnUiThread {
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setRecentsScreenshotEnabled(!enabled)
            }
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}

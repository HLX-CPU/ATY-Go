package com.hlx.atygo.control

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

data class ShizukuShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

object ShizukuBridge {
    private val allowedPrefixes = listOf(
        "dumpsys battery",
        "wm size",
        "wm density",
        "settings get ",
        "input keyevent ",
    )

    fun isBinderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun isAuthorized(): Boolean = try {
        isBinderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun requestPermission(requestCode: Int = 9001): Boolean = try {
        if (!isBinderAlive()) false
        else {
            Shizuku.requestPermission(requestCode)
            true
        }
    } catch (_: Throwable) {
        false
    }

    fun isCommandAllowed(command: String): Boolean {
        val trimmed = command.trim()
        if (trimmed.contains(";") || trimmed.contains("&&") || trimmed.contains("|") || trimmed.contains("`") || trimmed.contains("$(")) {
            return false
        }
        return allowedPrefixes.any { trimmed.startsWith(it) }
    }

    fun execShell(args: Array<String>, timeoutMs: Long = 10_000L): Result<ShizukuShellResult> {
        if (!isAuthorized()) {
            return Result.failure(IllegalStateException("Shizuku 尚未运行或未授权"))
        }
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            method.isAccessible = true
            val proc = method.invoke(null, args, null, null) as Process
            val out = proc.inputStream.bufferedReader().readText()
            val err = proc.errorStream.bufferedReader().readText()
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return Result.failure(IllegalStateException("Shizuku 命令执行超时"))
            }
            Result.success(ShizukuShellResult(proc.exitValue(), out.trim(), err.trim()))
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("Shizuku 执行失败：${t.cause?.message ?: t.message}", t))
        }
    }

    fun statusSummary(): String = when {
        !isBinderAlive() -> "未检测到 Shizuku 服务"
        !isAuthorized() -> "Shizuku 已运行但未授权"
        else -> "Shizuku 已就绪并授权"
    }
}

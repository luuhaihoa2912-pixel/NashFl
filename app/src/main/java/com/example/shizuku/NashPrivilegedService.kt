package com.example.shizuku

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

@Keep
class NashPrivilegedService : INashPrivilegedService.Stub {

    @Suppress("unused")
    private var context: Context? = null

    constructor(context: Context?) {
        this.context = context
    }

    constructor() {
        this.context = null
    }

    override fun destroy() {
        exitProcess(0)
    }

    override fun executeCommand(command: String?): String {
        val cmd = command?.trim().orEmpty()
        if (cmd.isEmpty()) return "ERR:EMPTY_COMMAND"
        return runShell(cmd)
    }

    override fun executeBatch(commands: Array<out String>?): String {
        if (commands.isNullOrEmpty()) return ""
        val sb = StringBuilder()
        for (cmd in commands) {
            val trimmed = cmd.trim()
            if (trimmed.isEmpty()) continue
            val res = runShell(trimmed)
            sb.append(trimmed).append(" => ").append(res).append('\n')
        }
        return sb.toString().trim()
    }

    override fun getTopActivityPackage(): String {
        val winOut = runShell("dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp' | head -n 3")
        val regex = Regex("""([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)/""")
        val fromWindow = regex.find(winOut)?.groupValues?.getOrNull(1)
        if (!fromWindow.isNullOrBlank()) return fromWindow

        val actOut = runShell("dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | head -n 2")
        return regex.find(actOut)?.groupValues?.getOrNull(1).orEmpty()
    }

    override fun readSystemProperty(key: String?): String {
        val safeKey = key?.replace(Regex("[^a-zA-Z0-9._-]"), "").orEmpty()
        if (safeKey.isEmpty()) return ""
        return runShell("getprop $safeKey").trim()
    }

    private fun runShell(cmd: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                if (output.isNotEmpty()) output.append('\n')
                output.append(line)
            }
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return "ERR:TIMEOUT"
            }
            val exitCode = process.exitValue()
            val text = output.toString().trim()
            if (exitCode == 0) {
                text.ifEmpty { "OK" }
            } else {
                "EXIT($exitCode): $text"
            }
        } catch (t: Throwable) {
            Log.e("NashPrivilegedService", "Command failed: $cmd", t)
            "ERR:${t.message}"
        }
    }
}

package com.photobank.vault

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import java.io.BufferedReader
import java.io.InputStreamReader

class CloudTunnel {
    private var session: Session? = null
    private var shell: ChannelShell? = null

    fun open(localPort: Int): String {
        close()
        val jsch = JSch()
        val next = jsch.getSession("photobank", "serveo.net", 22)
        next.setConfig("StrictHostKeyChecking", "no")
        next.setConfig("PreferredAuthentications", "keyboard-interactive,password")
        next.setUserInfo(EmptyAuth())
        next.connect(20_000)
        next.setPortForwardingR(80, "127.0.0.1", localPort)
        val channel = next.openChannel("shell") as ChannelShell
        channel.setPty(false)
        val reader = BufferedReader(InputStreamReader(channel.inputStream))
        channel.connect(15_000)
        session = next
        shell = channel
        val pattern = Regex("https://[a-z0-9.-]+\\.serveousercontent\\.com")
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            if (reader.ready()) {
                val line = reader.readLine() ?: break
                val match = pattern.find(line)
                if (match != null) {
                    drain(reader)
                    return match.value
                }
            } else {
                Thread.sleep(150)
            }
        }
        close()
        error("Cloud link did not start")
    }

    fun close() {
        try {
            shell?.disconnect()
        } catch (_: Exception) {
        }
        try {
            session?.disconnect()
        } catch (_: Exception) {
        }
        shell = null
        session = null
    }

    private fun drain(reader: BufferedReader) {
        Thread {
            try {
                while (reader.readLine() != null) {
                    // Keep the tunnel session drained so the SSH window stays open.
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private class EmptyAuth : UserInfo, UIKeyboardInteractive {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String = ""
        override fun promptPassword(message: String?): Boolean = true
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean = true
        override fun showMessage(message: String?) = Unit
        override fun promptKeyboardInteractive(
            destination: String?,
            name: String?,
            instruction: String?,
            prompt: Array<out String>?,
            echo: BooleanArray?,
        ): Array<String> = Array(prompt?.size ?: 0) { "" }
    }
}

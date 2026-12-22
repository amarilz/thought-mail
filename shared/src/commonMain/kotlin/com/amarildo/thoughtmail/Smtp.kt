package com.amarildo.thoughtmail

import kotlin.io.encoding.Base64
import kotlin.time.Clock

interface SmtpChannel {
    @Throws(Exception::class)
    fun secure()
    @Throws(Exception::class)
    fun line(): String
    @Throws(Exception::class)
    fun write(text: String)
    fun close()
}

class MailSettings(
    val gmail: Boolean, val address: String, val host: String, val port: Int,
    val startTls: Boolean, val username: String, val password: String
) {
    fun validate() {
        require(address.matches(Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+")))
        require(host.isNotBlank() && host.none { it.isWhitespace() } && port in 1..65535)
        require(username.isNotBlank() && password.isNotEmpty())
        require('\u0000' !in username && '\u0000' !in password)
    }
}

class SmtpSender {
    /** Blocking operation. The caller opens the connection on a worker thread. */
    @Throws(Exception::class)
    fun send(channel: SmtpChannel, settings: MailSettings, audio: ByteArray, id: String, timestamp: String) {
        try {
            settings.validate()
            require(id.matches(Regex("[a-zA-Z0-9-]{1,80}")))
            require(timestamp.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}")))
            fun reply(code: Int): List<String> {
                val lines = mutableListOf<String>()
                repeat(100) {
                    val line = channel.line()
                    check(line.take(3) == code.toString()) { "SMTP reply: " + line.take(3).filter(Char::isDigit) }
                    lines += line.drop(4).uppercase()
                    if (line.length == 3 || line.getOrNull(3) == ' ') return lines
                    check(line.getOrNull(3) == '-')
                }
                error("Too many SMTP reply lines")
            }
            fun command(text: String, code: Int): List<String> {
                channel.write(text + "\r\n")
                return reply(code)
            }

            if (!settings.startTls) channel.secure()
            reply(220)
            var extensions = command("EHLO thoughtmail.local", 250)
            if (settings.startTls) {
                check("STARTTLS" in extensions) { "STARTTLS unavailable" }
                command("STARTTLS", 220)
                channel.secure()
                extensions = command("EHLO thoughtmail.local", 250)
            }
            check(extensions.any { it.startsWith("AUTH ") && "PLAIN" in it.split(' ') })
            val auth = "\u0000${settings.username}\u0000${settings.password}".encodeToByteArray()
            command("AUTH PLAIN " + Base64.encode(auth), 235)
            command("MAIL FROM:<${settings.address}>", 250)
            command("RCPT TO:<${settings.address}>", 250)
            command("DATA", 354)
            val boundary = "thoughtmail-$id"
            val filename = "recording_" + timestamp.filter(Char::isDigit) + ".m4a"
            val now = Clock.System.now().toString()
            val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
            val month = months[now.substring(5, 7).toInt() - 1]
            val date = "${now.substring(8, 10)} $month ${now.take(4)} ${now.substring(11, 19)} +0000"
            val headers = listOf(
                "Date: $date",
                "From: ${settings.address}", "To: ${settings.address}",
                "Subject: [ThoughtMail] Voice note - $timestamp",
                "Message-ID: <$id@thoughtmail.local>", "MIME-Version: 1.0",
                "Content-Type: multipart/mixed; boundary=\"$boundary\"", "",
                "--$boundary", "Content-Type: text/plain; charset=UTF-8", "",
                "Voice recording captured with ThoughtMail.", "--$boundary",
                "Content-Type: audio/mp4", "Content-Disposition: attachment; filename=\"$filename\"",
                "Content-Transfer-Encoding: base64", ""
            )
            channel.write(headers.joinToString("\r\n", postfix = "\r\n"))
            channel.write(Base64.encode(audio).chunked(76).joinToString("\r\n"))
            channel.write("\r\n--$boundary--\r\n.\r\n")
            reply(250)
        } finally {
            channel.close()
        }
    }
}

interface SettingsVault {
    @Throws(Exception::class)
    fun read(): String
    @Throws(Exception::class)
    fun save(value: String)
}

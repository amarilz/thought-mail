package com.amarildo.thoughtmail

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.EOFException
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import java.util.concurrent.TimeUnit
import okio.buffer
import okio.sink

class AndroidSmtpChannel(
    private val host: String, private val port: Int,
    private val factory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
) : SmtpChannel {
    private var socket = Socket()

    init {
        try {
            socket.soTimeout = 15000
            socket.connect(InetSocketAddress(host, port), 15000)
        } catch (e: Exception) {
            socket.close()
            throw e
        }
    }

    private fun timedOutput() = socket.sink().apply { timeout().timeout(15, TimeUnit.SECONDS) }.buffer()
    private var output = timedOutput()

    override fun secure() {
        val tls = factory.createSocket(socket, host, port, true) as SSLSocket
        socket = tls
        tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        tls.startHandshake()
        output = timedOutput()
    }

    override fun write(text: String) {
        output.writeUtf8(text)
        output.flush()
    }
    override fun line(): String = buildString {
        val input = socket.getInputStream()
        while (length < 2048) {
            val byte = input.read()
            if (byte < 0) throw EOFException()
            if (byte == 10) return@buildString
            if (byte != 13) append(byte.toChar())
        }
        error("SMTP reply line too long")
    }
    override fun close() = socket.close()
}

class AndroidSettingsVault(context: Context) : SettingsVault {
    private val path = AtomicFile(File(context.noBackupFilesDir, "smtp-settings"))
    private val alias = "thoughtmail.smtp.settings"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    override fun save(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(value.encodeToByteArray())
        val stream = path.startWrite()
        try {
            stream.write(bytes)
            path.finishWrite(stream)
        } catch (e: Exception) {
            path.failWrite(stream)
            throw e
        }
    }
    override fun read(): String {
        val bytes = try { path.readFully() } catch (_: java.io.FileNotFoundException) { return "" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        return cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }
}

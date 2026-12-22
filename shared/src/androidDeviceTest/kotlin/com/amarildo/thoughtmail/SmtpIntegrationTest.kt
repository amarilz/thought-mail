package com.amarildo.thoughtmail

import androidx.test.platform.app.InstrumentationRegistry
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import kotlin.io.encoding.Base64
import org.junit.Test

class SmtpIntegrationTest {
    private fun vault() = AndroidSettingsVault(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun savesSyntheticSetting() {
        vault().save(requireNotNull(InstrumentationRegistry.getArguments().getString("token")))
    }

    @Test
    fun sendsAudioWithBothTlsModes() {
        val args = InstrumentationRegistry.getArguments()
        fun arg(name: String) = requireNotNull(args.getString(name))
        val password = vault().read()
        check(password == arg("token")) { "Saved setting did not survive process restart" }
        val root = CertificateFactory.getInstance("X.509")
            .generateCertificate(Base64.decode(arg("root")).inputStream())
        val trust = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("smtp-fixture", root)
        }
        val managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(trust) }
        val factory = SSLContext.getInstance("TLS").apply { init(null, managers.trustManagers, null) }.socketFactory
        for (mode in listOf("implicit", "starttls")) {
            val settings = MailSettings(false, "note@example.test", "localhost", arg(mode).toInt(),
                mode == "starttls", "note@example.test", password)
            val channel = AndroidSmtpChannel(settings.host, settings.port, factory)
            SmtpSender().send(channel, settings, Base64.decode(arg("audio")), "android-$mode", "2026-01-01 10:11:12")
        }
    }
}

package pe.johan.astra

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate

/** Builds a real site APK; the workflow then checks it with the Android build tools. */
class ApkMakerTest {
    @Test fun buildsSignedSiteApk() {
        val keystore = System.getenv("ASTRA_KEYSTORE")
        assumeTrue(keystore != null)
        val store = KeyStore.getInstance(File(keystore!!), "android".toCharArray())
        val key = store.getKey("androiddebugkey", "android".toCharArray()) as PrivateKey
        val certificate = store.getCertificate("androiddebugkey") as X509Certificate
        val unsigned = File("build/site-unsigned.apk")
        File("build/generated/shellAssets/shell.apk").inputStream().use {
            val icon = File("../shell/src/main/res/drawable-nodpi/icon.png").readBytes()
            ApkMaker.build(it, unsigned, "https://example.com/?a=1&b=ñ", "Prueba Señal", icon)
        }
        ApkMaker.sign(unsigned, File("build/site-test.apk"), key, certificate)
    }
}

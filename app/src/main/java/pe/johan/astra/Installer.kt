package pe.johan.astra

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.widget.Toast
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date
import javax.security.auth.x500.X500Principal

/** Builds, signs and installs a site's APK. */
object Installer {
    private const val ALIAS = "astra-sites"

    // The key lives in the phone's keystore: it cannot be exported and is unique to this install.
    private fun signingKey(): Pair<PrivateKey, X509Certificate> {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setCertificateSubject(X500Principal("CN=Astra sites"))
                    .setCertificateNotAfter(Date(2840140800000L)) // 2060
                    .build())
                generateKeyPair()
            }
        }
        return (store.getKey(ALIAS, null) as PrivateKey) to (store.getCertificate(ALIAS) as X509Certificate)
    }

    fun install(context: Context, url: String, name: String, icon: ByteArray) {
        val unsigned = File(context.cacheDir, "site-unsigned.apk")
        val signed = File(context.cacheDir, "site.apk")
        context.assets.open("shell.apk").use { ApkMaker.build(it, unsigned, url, name, icon) }
        val (key, certificate) = signingKey()
        ApkMaker.sign(unsigned, signed, key, certificate)

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ApkMaker.packageFor(url))
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("site.apk", 0, signed.length()).use { out ->
                signed.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // Mutable so the system can attach the result to this explicit intent.
            val result = PendingIntent.getBroadcast(context, id,
                Intent(context, InstallReceiver::class.java).putExtra("name", name),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            session.commit(result.intentSender)
        }
        unsigned.delete()
        signed.delete()
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val message = when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            PackageInstaller.STATUS_SUCCESS -> "${intent.getStringExtra("name")} instalada"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Instalación cancelada"
            else -> "No se pudo instalar: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}"
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}

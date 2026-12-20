package world.dmc.worker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/** Device identity key held by Android Keystore. */
object DeviceKeyManager {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS_PREFIX = "dmc.device.signing."

    private fun alias(context: Context): String = ALIAS_PREFIX + context.packageName

    fun createOrLoadPublicKey(context: Context): String {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val keyAlias = alias(context)
        if (!keyStore.containsAlias(keyAlias)) {
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build()
            generator.initialize(spec)
            generator.generateKeyPair()
        }
        val certificate = keyStore.getCertificate(keyAlias)
            ?: error("Device key certificate is unavailable")
        return Base64.encodeToString(certificate.publicKey.encoded, Base64.NO_WRAP)
    }

    fun createNewPublicKey(context: Context): String {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val keyAlias = alias(context)
        if (store.containsAlias(keyAlias)) store.deleteEntry(keyAlias)
        return createOrLoadPublicKey(context)
    }

    fun sign(context: Context, payload: ByteArray): ByteArray {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val privateKey = keyStore.getKey(alias(context), null)
            ?: error("Device signing key is not enrolled")
        return Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey as java.security.PrivateKey)
            update(payload)
            sign()
        }
    }
}

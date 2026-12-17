package org.freefsm.android.g5

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

internal enum class Part { Record, Attachment, Intent, Receipt }
internal enum class Loss { Revoked, Disabled, ReauthorizationFailed, ConfirmedDiscard }

// One process, one authority. A worker holds an opaque grant, never a key or open file.
internal class FictionalVault(private val root: File, private val now: () -> Long) {
    class Grant(val until: Long)
    private var active: Grant? = if (root.exists()) Grant(Long.MIN_VALUE) else null
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val pairing get() = root.listFiles()!!.single()

    @Synchronized fun pair(credential: String, until: Long): Grant {
        check(active == null && !root.exists())
        val folder = root.resolve(UUID.randomUUID().toString())
        check(folder.mkdirs())
        createKey("credential")
        write("credential", "token", credential)
        return Grant(until).also { active = it }
    }

    @Synchronized fun lockedGrant() = checkNotNull(active).also { check(!valid(it)) }

    // A successful, same-pairing authorization is an input to this proof.
    @Synchronized fun reauthorize(grant: Grant, until: Long): Grant? {
        if (active !== grant) return null
        check(decrypt("credential", "token").isNotEmpty())
        return Grant(until).also { active = it }
    }

    private fun valid(grant: Grant) = active === grant && now() < grant.until

    @Synchronized fun removeScope(grant: Grant, scope: String): Grant {
        check(active === grant)
        active = null
        destroy(scope)
        return Grant(grant.until).also { active = it }
    }

    private fun destroy(scope: String) {
        keys.deleteEntry(alias(scope))
        check(pairing.resolve(scope).deleteRecursively())
    }

    @Synchronized fun purge(grant: Grant, loss: Loss) {
        if (active !== grant) return
        when (loss) {
            Loss.Revoked, Loss.Disabled, Loss.ReauthorizationFailed, Loss.ConfirmedDiscard -> {
                active = null
                pairing.listFiles()!!.forEach { destroy(it.name) }
                check(root.deleteRecursively())
            }
        }
    }

    @Synchronized fun download(grant: Grant, scope: String, data: Map<Part, String>) {
        check(valid(grant))
        createKey(scope)
        data.forEach { (part, value) -> write(scope, part.name, value) }
    }

    @Synchronized fun read(grant: Grant, scope: String, part: Part): String? {
        if (!valid(grant) || !pairing.resolve(scope).resolve(part.name).exists()) return null
        return decrypt(scope, part.name)
    }

    @Synchronized fun complete(grant: Grant, scope: String, result: String): Boolean {
        if (read(grant, scope, Part.Intent) == null) return false
        write(scope, Part.Receipt.name, result)
        return true
    }

    private fun alias(scope: String) = "g5.${pairing.name}.$scope"

    private fun createKey(scope: String) {
        check(pairing.resolve(scope).mkdir())
        val spec = KeyGenParameterSpec.Builder(
            alias(scope), KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build()
        KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(spec)
            generateKey()
        }
    }

    private fun write(scope: String, name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keys.getKey(alias(scope), null))
        cipher.updateAAD(name.toByteArray())
        pairing.resolve(scope).resolve(name).writeBytes(cipher.iv + cipher.doFinal(value.toByteArray()))
    }

    private fun decrypt(scope: String, name: String): String {
        val bytes = pairing.resolve(scope).resolve(name).readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keys.getKey(alias(scope), null), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(name.toByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }
}

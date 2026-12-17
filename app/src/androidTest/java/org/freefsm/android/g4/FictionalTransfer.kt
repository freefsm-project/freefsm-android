package org.freefsm.android.g4

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val CHUNKS = 6
private const val KEY = "g4-fictional-file"

private fun fixture(index: Int) =
    ByteArray(if (index == CHUNKS - 1) 137 else 65536) { (it * 17 + index).toByte() }

private fun File.commit(bytes: ByteArray) {
    val stage = File(parentFile, "$name.tmp")
    stage.outputStream().use {
        it.write(bytes)
        it.fd.sync()
    }
    check(stage.renameTo(this))
}

/** One fictional File; only the controlled receiver and sender share this test sandbox. */
internal class FictionalTransfer(private val root: File) {
    private val progress = File(root, "checkpoint")
    private val operation = File(root, "operation")
    private val confirmation = File(root, "confirmation")
    private val receipt get() = File(root, "published-${UUID.fromString(operation.readText())}")
    val confirmed get() = confirmation.exists() && confirmation.readText() == operation.readText()
    val checkpoint get() = progress.readText().toInt()
    val publications get() = root.listFiles()!!.count { it.name.startsWith("published-") }

    fun capture() {
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        val key = generator.generateKey()
        repeat(CHUNKS) { seal(key, File(root, "source-$it"), fixture(it)) }
        operation.commit(UUID.randomUUID().toString().toByteArray())
        progress.commit("0".toByteArray())
    }

    private fun seal(key: SecretKey, file: File, bytes: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == 12)
        cipher.updateAAD(file.name.toByteArray())
        file.commit(cipher.iv + cipher.doFinal(bytes))
    }

    private fun open(key: SecretKey, file: File): ByteArray {
        val bytes = file.readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(file.name.toByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12)
    }

    private fun key() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        .getKey(KEY, null) as SecretKey

    fun sendThrough(end: Int, interruptBeforeCheckpoint: () -> Unit = {}) {
        val key = key()
        for (index in checkpoint until end) {
            val bytes = open(key, File(root, "source-$index"))
            val destination = File(root, "received-$index")
            if (destination.exists()) {
                // A lost acknowledgement must not append or overwrite bytes.
                check(open(key, destination).contentEquals(bytes))
            } else {
                seal(key, destination, bytes)
            }
            if (index + 1 == end) interruptBeforeCheckpoint()
            progress.commit((index + 1).toString().toByteArray())
        }
    }

    fun verify(expectedDigest: String): Boolean {
        if (checkpoint != CHUNKS) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val key = key()
        repeat(CHUNKS) {
            val bytes = open(key, File(root, "received-$it"))
            if (!bytes.contentEquals(fixture(it))) return false
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == expectedDigest
    }

    fun publish(expectedDigest: String, beforeConfirmation: () -> Unit = {}): Boolean {
        if (!verify(expectedDigest)) return false
        // The marker itself is the receiver's only publication effect and receipt.
        // An existing marker for this immutable operation is a successful retry.
        receipt.createNewFile()
        beforeConfirmation()
        return reconcile()
    }

    fun reconcile(): Boolean {
        if (!receipt.isFile) return false
        confirmation.commit(operation.readBytes())
        return confirmed
    }
}

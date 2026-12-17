package org.freefsm.android.g4

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import javax.crypto.AEADBadTagException
import org.junit.Assume.assumeNotNull
import org.junit.Test

class TransferProof {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val phase = InstrumentationRegistry.getArguments().getString("g4Phase")

    @Test
    fun transfer() {
        // Only the host script can supply the required process death and reboot.
        assumeNotNull(phase)
        runPhase(File(instrumentation.targetContext.noBackupFilesDir, "g4"))
        instrumentation.sendStatus(2, Bundle().apply { putString("g4", "PASS $phase") })
    }

    private fun runPhase(root: File) {
        when (phase) {
            "capture" -> {
                root.deleteRecursively()
                check(root.mkdirs())
                val file = FictionalTransfer(root)
                file.capture()
                check(file.checkpoint == 0 && file.publications == 0)
                file.sendThrough(2)
                check(file.checkpoint == 2 && file.publications == 0)
                interruptHere()
            }
            "resume" -> {
                val file = FictionalTransfer(root)
                check(file.checkpoint == 2)
                // Make starting over impossible, even if a retry would deduplicate.
                check(File(root, "source-0").renameTo(File(root, "held-0")))
                val next = File(root, "source-2")
                val original = next.readBytes()
                next.writeBytes(File(root, "source-1").readBytes())
                try {
                    file.sendThrough(3)
                    error("Reordered chunk accepted")
                } catch (_: AEADBadTagException) {
                    check(file.checkpoint == 2 && file.publications == 0)
                }
                next.writeBytes(original)
                file.sendThrough(4) {
                    instrumentation.sendStatus(2, Bundle().apply {
                        putString("g4Operation", File(root, "operation").readText())
                    })
                    interruptHere()
                }
                error("Missed checkpoint interruption")
            }
            "complete" -> {
                check(File(root, "operation").readText() ==
                    InstrumentationRegistry.getArguments().getString("g4Operation"))
                val file = FictionalTransfer(root)
                check(file.checkpoint == 3 && file.publications == 0)
                val fourth = File(root, "received-3").readBytes()
                file.sendThrough(6)
                check(File(root, "received-3").readBytes().contentEquals(fourth))
                check(file.checkpoint == 6 && file.publications == 0)
                check(!file.publish("00".repeat(32)))
                check(file.verify(DIGEST))
                check(file.publications == 0 && !file.confirmed)
            }
            "publish" -> {
                val file = FictionalTransfer(root)
                check(file.publications == 0 && !file.confirmed)
                file.publish(DIGEST) {
                    check(file.publications == 1 && !file.confirmed)
                    interruptHere()
                }
                error("Confirmation unexpectedly delivered")
            }
            "recover" -> {
                val file = FictionalTransfer(root)
                check(!file.confirmed && file.publications == 1)
                check(file.reconcile())
                check(file.confirmed && file.publications == 1)
                check(file.publish(DIGEST))
                check(file.publications == 1 && file.verify(DIGEST))
            }
            else -> error("Unknown phase")
        }
    }

    private fun interruptHere() {
        instrumentation.sendStatus(2, Bundle().apply { putString("g4", "READY $phase") })
        Thread.sleep(120_000)
        error("Host failed to interrupt")
    }

    private companion object {
        // SHA-256 of 327817 bytes: byte i = (17*i + floor(i/65536)) mod 256.
        const val DIGEST = "ec528acdec3f2bddcaff239ca68eee9c312e9ad32d183c6f506ead398781bc37"
    }
}

package gr.erevos.calendar.sync

import android.content.Context
import android.net.Uri
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Rec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.IOException

/**
 * Encrypted backup file (for a USB stick, an SD card, another PC…).
 * Only a device of the same family can open it.
 */
object Backup {
    private val MAGIC = "ERVBAK1\n".toByteArray(Charsets.US_ASCII)

    fun export(ctx: Context, uri: Uri): Int {
        val fam = Graph.prefs.family.value ?: throw IOException("Δεν υπάρχει οικογένεια")
        val recs = Graph.store.all()
        val payload = JsonArray(recs.map { it.toJson() }).toString().toByteArray(Charsets.UTF_8)
        val sealed = Crypto.seal(fam.backupKey, payload, fam.id.toByteArray(Charsets.UTF_8))
        val os = ctx.contentResolver.openOutputStream(uri) ?: throw IOException("Δεν άνοιξε το αρχείο")
        os.use {
            it.write(MAGIC)
            it.write(sealed)
        }
        return recs.size
    }

    /** Returns how many records were newer than ours and got applied. */
    fun import(ctx: Context, uri: Uri): Int {
        val fam = Graph.prefs.family.value ?: throw IOException("Δεν υπάρχει οικογένεια")
        val ins = ctx.contentResolver.openInputStream(uri) ?: throw IOException("Δεν άνοιξε το αρχείο")
        val bytes = ins.use { it.readBytes() }
        if (bytes.size <= MAGIC.size || !bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw IOException("Δεν είναι αντίγραφο Erevos")
        }
        val plain = try {
            Crypto.open(fam.backupKey, bytes.copyOfRange(MAGIC.size, bytes.size), fam.id.toByteArray(Charsets.UTF_8))
        } catch (e: Exception) {
            throw IOException("Το αντίγραφο ανήκει σε άλλη οικογένεια ή είναι κατεστραμμένο")
        }
        val arr = Json.parseToJsonElement(String(plain, Charsets.UTF_8)).jsonArray
        return Graph.store.merge(arr.map { Rec.fromJson(it.jsonObject) })
    }
}

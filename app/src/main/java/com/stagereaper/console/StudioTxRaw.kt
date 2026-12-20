package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * v7.4 — cache bruto da transcrição (`tx_raw.bin` na pasta da música). Guarda o que as redes neurais devolveram, antes de
 * qualquer chave do pós-processamento:
 *  • MuScriptor: os TOKENS de cada bloco de 5 s (o decodificador roda de novo em milissegundos, com ou sem costura), as
 *    pistas que ficaram com ele e as notas que o portão guitarra × teclado mandou para o teclado;
 *  • demais motores (ADTOF com velocity real, RMVPE/PESTO, Transkun, Basic Pitch): as notas como saíram;
 *  • grade final (já com o Tempo 1 da bateria), cifra, curva f0 da voz (cents, 10 ms), ataques e envelope RMS do VS.
 * Chave: SHA-256 do VS + do .beatmap + dos modelos/motores usados. Qualquer diferença = cache inválido.
 */
class TxRaw(
    val key: String,
    /** Motores/modelos/pedido usados (entra na [key]; a regeneração recalcula a chave com o VS e o .beatmap atuais). */
    val engines: String,
    val title: String,
    val artist: String,
    val gridJson: String,
    val chordBeats: List<String?>?,
    val cifraSyncJson: String?,
    /** Ordem das pistas da v7.3: [Slot.mu] = vem do MuScriptor; senão [Slot.notes] do motor que a escreveu. */
    val slots: List<Slot>,
    val mu: Mu?,
    val voiceF0: FloatArray?,
    val onsets: DoubleArray?,
    val env: FloatArray?
) {
    class Slot(val part: Part, val mu: Boolean, val notes: List<TxNote>)

    class Chunk(val seek: Double, val next: Double, val tokens: IntArray) {
        val nextOrNull: Double? get() = next.takeIf { it >= 0.0 }
    }

    class Mu(
        val chunks: List<Chunk>,
        val hasVoice: Boolean,
        /** Notas de "guitarra" que o portão de dominância mandou para o teclado (chave: [movedKey]). */
        val moved: Set<Long>,
        val keysOnMu: Boolean,
        /** Re-scan de solo (v7.1): notas novas e janelas (s) — aplicado depois da decodificação. */
        val soloFresh: List<TxNote>,
        val soloSec: List<Pair<Double, Double>>,
        /** V7.5 (S25, formato 2): nota ([movedKey]) → pista (ordinal de [Part]) decidida pelo rótulo do stem HD. */
        val relabel: Map<Long, Int> = emptyMap()
    )

    companion object {
        const val FILE = "tx_raw.bin"
        private const val MAGIC = 0x53525458 // "SRTX"
        /** 2 = V7.5 (rótulo pelo stem HD no cache). O formato 1 ainda é lido (sem trocas de rótulo). */
        private const val VERSION = 2
        const val ENV_HOP_SEC = 0.01

        fun movedKey(pitch: Int, start: Double): Long = pitch.toLong() * 100_000_000L + Math.round(start * 100.0)

        /** Chave do cache: hash do VS (bytes do PCM), do .beatmap e da lista de motores/modelos. */
        fun keyOf(vsPcm: File?, beatMapJson: String?, engines: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            if (vsPcm != null && vsPcm.isFile) FileInputStream(vsPcm).use { inp ->
                val buf = ByteArray(1 shl 16)
                while (true) { val n = inp.read(buf); if (n <= 0) break; md.update(buf, 0, n) }
            }
            md.update(0)
            md.update((beatMapJson ?: "").toByteArray(Charsets.UTF_8))
            md.update(0)
            md.update(engines.toByteArray(Charsets.UTF_8))
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        fun write(file: File, r: TxRaw) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            DataOutputStream(FileOutputStream(tmp).buffered()).use { o ->
                o.writeInt(MAGIC); o.writeInt(VERSION)
                o.writeUTF(r.key); writeBig(o, r.engines); o.writeUTF(r.title); o.writeUTF(r.artist)
                writeBig(o, r.gridJson)
                o.writeInt(r.chordBeats?.size ?: -1)
                r.chordBeats?.forEach { c -> o.writeBoolean(c != null); if (c != null) o.writeUTF(c) }
                o.writeBoolean(r.cifraSyncJson != null); r.cifraSyncJson?.let { writeBig(o, it) }
                o.writeInt(r.slots.size)
                for (s in r.slots) { o.writeInt(s.part.ordinal); o.writeBoolean(s.mu); writeNotes(o, s.notes) }
                o.writeBoolean(r.mu != null)
                r.mu?.let { m ->
                    o.writeInt(m.chunks.size)
                    for (c in m.chunks) { o.writeDouble(c.seek); o.writeDouble(c.next); o.writeInt(c.tokens.size); for (t in c.tokens) o.writeShort(t) }
                    o.writeBoolean(m.hasVoice); o.writeBoolean(m.keysOnMu)
                    o.writeInt(m.moved.size); for (k in m.moved) o.writeLong(k)
                    writeNotes(o, m.soloFresh)
                    o.writeInt(m.soloSec.size); for ((a, b) in m.soloSec) { o.writeDouble(a); o.writeDouble(b) }
                    o.writeInt(m.relabel.size); for ((k, v) in m.relabel) { o.writeLong(k); o.writeInt(v) }
                }
                writeFloats(o, r.voiceF0)
                o.writeInt(r.onsets?.size ?: -1); r.onsets?.forEach { o.writeFloat(it.toFloat()) }
                writeFloats(o, r.env)
            }
            if (!tmp.renameTo(file)) { file.delete(); check(tmp.renameTo(file)) { "cache bruto não gravado" } }
        }

        fun read(file: File): TxRaw? = runCatching {
            DataInputStream(FileInputStream(file).buffered()).use { i ->
                check(i.readInt() == MAGIC) { "formato" }
                val version = i.readInt()
                check(version == 1 || version == VERSION) { "formato" }
                val key = i.readUTF(); val engines = readBig(i); val title = i.readUTF(); val artist = i.readUTF()
                val grid = readBig(i)
                val nc = i.readInt()
                val chords = if (nc < 0) null else List(nc) { if (i.readBoolean()) i.readUTF() else null }
                val sync = if (i.readBoolean()) readBig(i) else null
                val slots = List(i.readInt()) { Slot(Part.entries[i.readInt()], i.readBoolean(), readNotes(i)) }
                val mu = if (!i.readBoolean()) null else {
                    val chunks = List(i.readInt()) {
                        val s = i.readDouble(); val n = i.readDouble()
                        Chunk(s, n, IntArray(i.readInt()) { i.readShort().toInt() and 0xFFFF })
                    }
                    val hv = i.readBoolean(); val keys = i.readBoolean()
                    val moved = HashSet<Long>().apply { repeat(i.readInt()) { add(i.readLong()) } }
                    val fresh = readNotes(i)
                    val sec = List(i.readInt()) { i.readDouble() to i.readDouble() }
                    val relabel = if (version < 2) emptyMap() else HashMap<Long, Int>().apply { repeat(i.readInt()) { put(i.readLong(), i.readInt()) } }
                    Mu(chunks, hv, moved, keys, fresh, sec, relabel)
                }
                val f0 = readFloats(i)
                val no = i.readInt()
                val on = if (no < 0) null else DoubleArray(no) { i.readFloat().toDouble() }
                val env = readFloats(i)
                TxRaw(key, engines, title, artist, grid, chords, sync, slots, mu, f0, on, env)
            }
        }.getOrNull()

        private fun writeBig(o: DataOutputStream, s: String) { val b = s.toByteArray(Charsets.UTF_8); o.writeInt(b.size); o.write(b) }
        private fun readBig(i: DataInputStream): String { val b = ByteArray(i.readInt()); i.readFully(b); return String(b, Charsets.UTF_8) }

        private fun writeNotes(o: DataOutputStream, ns: List<TxNote>) {
            o.writeInt(ns.size)
            for (n in ns) { o.writeDouble(n.start); o.writeDouble(n.end); o.writeShort(n.key); o.writeShort(n.velocity) }
        }

        private fun readNotes(i: DataInputStream): List<TxNote> =
            List(i.readInt()) { TxNote(i.readDouble(), i.readDouble(), i.readShort().toInt(), i.readShort().toInt()) }

        private fun writeFloats(o: DataOutputStream, a: FloatArray?) { o.writeInt(a?.size ?: -1); a?.forEach { o.writeFloat(it) } }
        private fun readFloats(i: DataInputStream): FloatArray? { val n = i.readInt(); return if (n < 0) null else FloatArray(n) { i.readFloat() } }
    }
}

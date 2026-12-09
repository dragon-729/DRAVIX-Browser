package com.dravix.browser.adblock

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Binary cache of a parsed filter list, so a start does not have to parse the list text again.
 * It is only valid for the exact list file it was made from (length and modification time) and is
 * optional: any problem reading or writing it falls back to parsing.
 */
object FilterCache {
    private const val MAGIC = 0x44525631 // "DRV1"
    private const val VERSION = 1

    fun write(file: File, sourceLength: Long, sourceModified: Long, category: Int, filters: List<ParsedFilter>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            DataOutputStream(BufferedOutputStream(tmp.outputStream(), 64 * 1024)).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)
                out.writeLong(sourceLength)
                out.writeLong(sourceModified)
                out.writeInt(category)
                out.writeInt(filters.size)
                for (f in filters) {
                    when (f) {
                        is NetworkFilter -> { out.writeByte(0); f.rule.writeTo(out) }
                        is CosmeticFilter -> { out.writeByte(1); writeCosmetic(out, f) }
                    }
                }
            }
            if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
        } catch (e: Exception) {
            tmp.delete()
        }
    }

    /** The cached rules, or null when the cache is missing, stale or unreadable. */
    fun read(file: File, sourceLength: Long, sourceModified: Long, category: Int): List<ParsedFilter>? {
        if (!file.exists()) return null
        return try {
            DataInputStream(BufferedInputStream(file.inputStream(), 64 * 1024)).use { inp ->
                if (inp.readInt() != MAGIC || inp.readInt() != VERSION) return null
                if (inp.readLong() != sourceLength || inp.readLong() != sourceModified || inp.readInt() != category) return null
                val n = inp.readInt()
                if (n < 0 || n > 5_000_000) return null
                val out = ArrayList<ParsedFilter>(n)
                repeat(n) {
                    when (inp.readUnsignedByte()) {
                        0 -> out.add(NetworkFilter(NetworkRule.readFrom(inp, category)))
                        1 -> out.add(readCosmetic(inp))
                        else -> return null
                    }
                }
                out
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun writeCosmetic(out: DataOutputStream, f: CosmeticFilter) {
        out.writeUTF(f.selector)
        out.writeBoolean(f.isException)
        out.writeShort(f.include.size); f.include.forEach { out.writeUTF(it) }
        out.writeShort(f.exclude.size); f.exclude.forEach { out.writeUTF(it) }
    }

    private fun readCosmetic(inp: DataInputStream): CosmeticFilter {
        val selector = inp.readUTF()
        val isException = inp.readBoolean()
        val include = List(inp.readShort().toInt()) { inp.readUTF() }
        val exclude = List(inp.readShort().toInt()) { inp.readUTF() }
        return CosmeticFilter(selector, include, exclude, isException)
    }
}

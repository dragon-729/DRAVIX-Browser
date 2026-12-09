package com.dravix.browser.adblock

import java.io.DataInputStream
import java.io.DataOutputStream

enum class RequestType(val bit: Int) {
    DOCUMENT(1), SUBDOCUMENT(2), SCRIPT(4), IMAGE(8), STYLESHEET(16), XHR(32),
    FONT(64), MEDIA(128), PING(256), WEBSOCKET(512), OTHER(1024),
}

/** Which kind of list a rule came from; used for the dashboard breakdown. */
object Category {
    const val STARTER = 0
    const val ADS = 1
    const val PRIVACY = 2
    const val CUSTOM = 3
    const val USER = 4
    const val COUNT = 5
}

private const val PARTY_ANY = 0
const val PARTY_THIRD = 1
const val PARTY_FIRST = 2

/** One Adblock-Plus-syntax network rule, compiled to literal segments split on '*'. */
class NetworkRule(
    private val segments: Array<String>,
    private val anchorStart: Boolean,
    private val anchorDomain: Boolean,
    private val anchorEnd: Boolean,
    private val typeMask: Int,
    private val notTypeMask: Int,
    private val party: Int,
    private val includeDomains: Array<String>?,
    private val excludeDomains: Array<String>?,
    val isException: Boolean,
    val important: Boolean,
    val category: Int,
) {
    /** Cheap checks on request context (type, party, page domain) before the pattern is tested. */
    fun appliesTo(type: RequestType, thirdParty: Boolean, pageHost: String): Boolean {
        if (typeMask != 0) {
            if ((typeMask and type.bit) == 0) return false
        } else if (type == RequestType.DOCUMENT) {
            return false
        }
        if ((notTypeMask and type.bit) != 0) return false
        if (party == PARTY_THIRD && !thirdParty) return false
        if (party == PARTY_FIRST && thirdParty) return false
        if (includeDomains != null && includeDomains.none { DomainUtils.domainMatches(pageHost, it) }) return false
        if (excludeDomains != null && excludeDomains.any { DomainUtils.domainMatches(pageHost, it) }) return false
        return true
    }

    /** Tests the pattern against a lower-cased [url] whose host spans [hostStart, hostEnd). */
    fun matches(url: String, hostStart: Int, hostEnd: Int): Boolean {
        if (anchorDomain) {
            var s = hostStart
            while (s < hostEnd) {
                if (matchFrom(url, s)) return true
                val dot = url.indexOf('.', s)
                if (dot < 0 || dot >= hostEnd) break
                s = dot + 1
            }
            return false
        }
        if (anchorStart) return matchFrom(url, 0)
        for (s in 0..url.length) if (matchFrom(url, s)) return true
        return false
    }

    private fun matchFrom(url: String, start: Int): Boolean {
        val end = matchAt(url, start, segments[0])
        return end >= 0 && matchRest(url, end)
    }

    private fun matchRest(url: String, from: Int): Boolean {
        val last = segments.size - 1
        if (last == 0) return !anchorEnd || from == url.length
        var pos = from
        for (k in 1..last) {
            val seg = segments[k]
            var found = -1
            var j = pos
            while (j <= url.length) {
                val e = matchAt(url, j, seg)
                if (e >= 0 && (k != last || !anchorEnd || e == url.length)) { found = e; break }
                j++
            }
            if (found < 0) return false
            pos = found
        }
        return true
    }

    /** Matches [seg] at [pos]; '^' matches one separator character or the end of the URL. Returns the end index or -1. */
    private fun matchAt(url: String, pos: Int, seg: String): Int {
        var u = pos
        for (c in seg) {
            if (c == '^') {
                if (u == url.length) continue
                if (!isSeparator(url[u])) return -1
                u++
            } else {
                if (u >= url.length || url[u] != c) return -1
                u++
            }
        }
        return u
    }

    private fun isSeparator(c: Char) =
        !(c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-' || c == '.' || c == '%')

    /** Longest alphanumeric run that is guaranteed to appear as a whole token in any matching URL (null if none). */
    internal fun bestToken(): String? {
        val startAnchored = anchorStart || anchorDomain
        var best: String? = null
        for ((k, seg) in segments.withIndex()) {
            var i = 0
            while (i < seg.length) {
                if (!isTokenChar(seg[i])) { i++; continue }
                var j = i + 1
                while (j < seg.length && isTokenChar(seg[j])) j++
                val left = i > 0 || (k == 0 && startAnchored)
                val right = j < seg.length || (k == segments.lastIndex && anchorEnd)
                if (left && right && j - i >= 2 && (best == null || j - i > best.length)) best = seg.substring(i, j)
                i = j
            }
        }
        return best
    }

    /** Binary form used by [FilterCache]. The category is stored once per cache file, not per rule. */
    internal fun writeTo(out: DataOutputStream) {
        check(segments.size <= 255)
        out.writeByte(segments.size)
        for (seg in segments) out.writeUTF(seg)
        var flags = 0
        if (anchorStart) flags = flags or 1
        if (anchorDomain) flags = flags or 2
        if (anchorEnd) flags = flags or 4
        if (isException) flags = flags or 8
        if (important) flags = flags or 16
        out.writeByte(flags)
        out.writeShort(typeMask)
        out.writeShort(notTypeMask)
        out.writeByte(party)
        writeStrings(out, includeDomains)
        writeStrings(out, excludeDomains)
    }

    companion object {
        internal fun isTokenChar(c: Char) = c in 'a'..'z' || c in '0'..'9'

        private fun writeStrings(out: DataOutputStream, values: Array<String>?) {
            if (values == null) { out.writeShort(-1); return }
            out.writeShort(values.size)
            for (v in values) out.writeUTF(v)
        }

        private fun readStrings(inp: DataInputStream): Array<String>? {
            val n = inp.readShort().toInt()
            return if (n < 0) null else Array(n) { inp.readUTF() }
        }

        internal fun readFrom(inp: DataInputStream, category: Int): NetworkRule {
            val segments = Array(inp.readUnsignedByte()) { inp.readUTF() }
            val flags = inp.readUnsignedByte()
            val typeMask = inp.readShort().toInt()
            val notMask = inp.readShort().toInt()
            val party = inp.readUnsignedByte()
            val include = readStrings(inp)
            val exclude = readStrings(inp)
            return NetworkRule(
                segments, (flags and 1) != 0, (flags and 2) != 0, (flags and 4) != 0,
                typeMask, notMask, party, include, exclude, (flags and 8) != 0, (flags and 16) != 0, category,
            )
        }
    }
}

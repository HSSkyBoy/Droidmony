package droidmony

/** Platform-independent parsing, validation, and formatting for host Wi-Fi scan results and credentials. */
object WifiScan {
    const val PLACEHOLDER_PSK = "msh-no-password"
    const val MAX_APS = 64

    data class Ap(val ssid: String, val bssid: String, val freq: Int, val rssi: Int, val sec: Int, val std: Int)

    fun cleanSsid(raw: String): String {
        if (raw.isEmpty()) return ""
        val sanitized = buildString(raw.length) {
            for (ch in raw) append(if (ch == '\r' || ch == '\n' || ch == '\t') ' ' else ch)
        }
        if (sanitized.isEmpty()) return ""
        val out = StringBuilder()
        var bytes = 0
        var i = 0
        while (i < sanitized.length) {
            val ch = sanitized[i]
            val next = if (ch.isHighSurrogate() && i + 1 < sanitized.length && sanitized[i + 1].isLowSurrogate()) {
                sanitized.substring(i, i + 2)
            } else {
                ch.toString()
            }
            val add = next.encodeToByteArray().size
            if (bytes + add > 32) break
            out.append(next)
            bytes += add
            i += next.length
        }
        return out.toString()
    }

    fun validBssid(bssid: String): Boolean {
        val norm = bssid.trim().lowercase()
        val parts = norm.split(':')
        if (parts.size != 6) return false
        if (norm == "00:00:00:00:00:00") return false
        return parts.all { p -> p.length == 2 && p.all { it in '0'..'9' || it in 'a'..'f' } }
    }

    fun secFromFlags(flags: String): Int {
        val u = flags.uppercase()
        return when {
            "SAE" in u -> 4
            "OWE" in u -> 6
            "EAP" in u -> 3
            "PSK" in u || "WPA" in u || "RSN" in u -> 2
            "WEP" in u -> 1
            else -> 0
        }
    }

    fun cmdSecArg(sec: Int): String = when (sec) {
        0 -> "open"
        6 -> "owe"
        4 -> "wpa3"
        1 -> "wep"
        else -> "wpa2"
    }

    fun isPlaceholderSecret(s: String): Boolean = s == PLACEHOLDER_PSK

    fun isRawHexPsk(s: String): Boolean =
        s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    fun validSecret(sec: Int, pass: String): Boolean = when (sec) {
        0, 6 -> true
        1 -> !isPlaceholderSecret(pass) && pass.isNotEmpty() && pass.length <= 64
        4 -> !isPlaceholderSecret(pass) && pass.encodeToByteArray().size in 1..63
        2 -> !isPlaceholderSecret(pass) && (isRawHexPsk(pass) || pass.encodeToByteArray().size in 8..63)
        else -> false
    }

    fun formatScan(aps: List<Ap>, max: Int = MAX_APS): String {
        val seen = HashSet<String>()
        val kept = ArrayList<Ap>(aps.size)
        for (ap in aps) {
            val bssid = ap.bssid.trim().lowercase()
            if (!validBssid(bssid) || ap.freq <= 0) continue
            val ssid = cleanSsid(ap.ssid)
            if (ssid.isEmpty()) continue
            val rssi = if (ap.rssi >= 0 || ap.rssi < -120) -60 else ap.rssi
            kept += Ap(ssid, bssid, ap.freq, rssi, ap.sec, ap.std)
        }
        kept.sortByDescending { it.rssi }
        val sb = StringBuilder()
        var n = 0
        for (ap in kept) {
            if (!seen.add(ap.bssid)) continue
            sb.append(ap.bssid).append('\t')
                .append(ap.freq).append('\t')
                .append(ap.rssi).append('\t')
                .append(ap.sec).append('\t')
                .append(ap.std).append('\t')
                .append(ap.ssid).append('\n')
            if (++n >= max) break
        }
        return sb.toString()
    }

    fun parseCmdScanResults(output: String): List<Ap> {
        val out = ArrayList<Ap>()
        val headRegex = Regex("""^([0-9a-fA-F:]{17})\s+(\d+)\s+(-?\d+)\s+(\S+)\s+(.*)$""")
        for (raw in output.lineSequence()) {
            val line = raw.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("BSSID")) continue
            val m = headRegex.matchEntire(line) ?: continue
            val bssid = m.groupValues[1].lowercase()
            if (!validBssid(bssid)) continue
            val freq = m.groupValues[2].toIntOrNull() ?: continue
            val rssi = m.groupValues[3].toIntOrNull() ?: continue
            var rest = m.groupValues[5].trim()
            if (rest.isEmpty()) continue
            // Strip contiguous trailing [FLAG] capability groups so '[' inside SSIDs (e.g. "My [5G] Home") stays intact.
            var end = rest.length
            var foundFlags = false
            while (end > 0 && rest[end - 1] == ']') {
                val open = rest.lastIndexOf('[', end - 1)
                if (open < 0) break
                val group = rest.substring(open + 1, end - 1)
                // Only treat as a capability flag if it doesn't contain nested brackets.
                if ('[' in group) break
                // Check whether a whitespace separator or another flag precedes this '['.
                if (open > 0 && rest[open - 1] != ']' && !rest[open - 1].isWhitespace()) break
                end = open
                foundFlags = true
            }
            val flags = if (foundFlags) rest.substring(end).trim() else ""
            val ssid = (if (foundFlags) rest.substring(0, end) else rest).trim()
            if (ssid.isEmpty()) continue
            out += Ap(ssid, bssid, freq, rssi, secFromFlags(flags), 0)
        }
        return out
    }
}

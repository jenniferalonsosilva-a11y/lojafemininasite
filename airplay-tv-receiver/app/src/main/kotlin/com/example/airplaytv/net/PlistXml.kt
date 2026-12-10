package com.example.airplaytv.net

/** Gerador minimo de Property List XML (o iOS recusa JSON nestes endpoints). */
object PlistXml {

    fun document(root: Map<String, Any?>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" ")
        append("\"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n")
        append("<plist version=\"1.0\">\n")
        appendValue(this, root, 0)
        append("</plist>\n")
    }

    private fun appendValue(sb: StringBuilder, value: Any?, indent: Int) {
        val pad = "  ".repeat(indent)
        when (value) {
            is Map<*, *> -> {
                sb.append(pad).append("<dict>\n")
                for ((k, v) in value) {
                    if (v == null) continue
                    sb.append(pad).append("  <key>").append(escape(k.toString())).append("</key>\n")
                    appendValue(sb, v, indent + 1)
                }
                sb.append(pad).append("</dict>\n")
            }
            is List<*> -> {
                sb.append(pad).append("<array>\n")
                value.forEach { appendValue(sb, it, indent + 1) }
                sb.append(pad).append("</array>\n")
            }
            is Boolean -> sb.append(pad).append(if (value) "<true/>\n" else "<false/>\n")
            is Double -> sb.append(pad).append("<real>").append(value).append("</real>\n")
            is Float -> sb.append(pad).append("<real>").append(value).append("</real>\n")
            is Number -> sb.append(pad).append("<integer>").append(value).append("</integer>\n")
            is ByteArray -> sb.append(pad).append("<data>")
                .append(android.util.Base64.encodeToString(value, android.util.Base64.NO_WRAP))
                .append("</data>\n")
            else -> sb.append(pad).append("<string>").append(escape(value.toString())).append("</string>\n")
        }
    }

    private fun escape(s: String) = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}

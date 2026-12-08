package dev.dvnvdx.androidiv.core.vfs

/** Normalises OIV-style Windows paths to the `/`-separated paths used internally. */
object PathUtil {
    fun normalize(path: String): String {
        val replaced = path.replace('\\', '/')
        val parts = ArrayDeque<String>()
        for (part in replaced.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(part)
            }
        }
        return parts.joinToString("/")
    }

    fun join(base: String, relative: String): String {
        val a = normalize(base)
        val b = normalize(relative)
        return when {
            a.isEmpty() -> b
            b.isEmpty() -> a
            else -> "$a/$b"
        }
    }

    fun parent(path: String): String {
        val normalized = normalize(path)
        val index = normalized.lastIndexOf('/')
        return if (index < 0) "" else normalized.substring(0, index)
    }

    fun fileName(path: String): String {
        val normalized = normalize(path)
        val index = normalized.lastIndexOf('/')
        return if (index < 0) normalized else normalized.substring(index + 1)
    }

    fun parts(path: String): List<String> = normalize(path).split('/').filter { it.isNotEmpty() }
}

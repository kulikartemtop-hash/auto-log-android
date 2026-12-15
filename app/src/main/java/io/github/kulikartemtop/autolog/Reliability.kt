package io.github.kulikartemtop.autolog

import java.io.File
import java.security.MessageDigest

/** Power-of-two sampling using rounded-up output dimensions, independent of Android defaults. */
internal fun coverSampleSize(width: Int, height: Int, maxEdge: Int = 2048): Int {
    require(width > 0 && height > 0 && maxEdge >= 2)
    val edge = maxOf(width, height).toLong()
    var sample = 1
    while ((edge + sample - 1) / sample > maxEdge) sample *= 2
    return sample
}

/** Reused and freshly downloaded files both have to match the release byte-for-byte. */
internal fun apkMatchesRelease(apk: File, expectedSize: Long, expectedDigest: String): Boolean {
    if (!apk.isFile || expectedSize <= 0 || apk.length() != expectedSize) return false
    val digest = MessageDigest.getInstance("SHA-256")
    apk.inputStream().use { input ->
        val buf = ByteArray(65536)
        var count = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            count += n
            if (count > expectedSize) return false
            digest.update(buf, 0, n)
        }
        if (count != expectedSize) return false
    }
    return "sha256:" + digest.digest().joinToString("") { "%02x".format(it) } == expectedDigest
}

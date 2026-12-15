package io.github.kulikartemtop.autolog

/** Power-of-two sampling using rounded-up output dimensions, independent of Android defaults. */
internal fun coverSampleSize(width: Int, height: Int, maxEdge: Int = 2048): Int {
    require(width > 0 && height > 0 && maxEdge >= 2)
    val edge = maxOf(width, height).toLong()
    var sample = 1
    while ((edge + sample - 1) / sample > maxEdge) sample *= 2
    return sample
}

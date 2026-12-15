package io.github.kulikartemtop.autolog

fun isNewer(tag: String, installed: String): Boolean {
    fun parts(name: String): List<Int>? {
        if (!Regex("v?[0-9]+[.][0-9]+[.][0-9]+").matches(name)) return null
        return name.removePrefix("v").split('.').map { it.toIntOrNull() ?: return null }
    }
    val a = parts(tag) ?: return false
    val b = parts(installed) ?: return false
    val i = a.indices.firstOrNull { a[it] != b[it] } ?: return false
    return a[i] > b[i]
}

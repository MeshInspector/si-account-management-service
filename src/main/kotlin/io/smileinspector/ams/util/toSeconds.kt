package io.smileinspector.ams.util

fun Int.toSeconds(): Long {
    return this * 24 * 60 * 60L
}

fun Int.toHours(): Long {
    return this * 24L
}

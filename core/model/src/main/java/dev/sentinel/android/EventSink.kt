package dev.sentinel.android

fun interface EventSink {
    fun record(category: String, message: String)
}

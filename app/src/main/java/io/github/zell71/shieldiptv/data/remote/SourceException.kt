package io.github.zell71.shieldiptv.data.remote

/** A refresh problem with a message that is safe to show: it never contains a URL or login. */
open class SourceException(message: String) : Exception(message)

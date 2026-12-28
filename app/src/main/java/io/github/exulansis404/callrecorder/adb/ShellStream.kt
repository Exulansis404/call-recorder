package io.github.exulansis404.callrecorder.adb

import java.io.InputStream
import java.io.OutputStream

/** A connection to a command that runs as Android's shell user. */
class ShellStream(val input: InputStream, val output: OutputStream, val close: () -> Unit)

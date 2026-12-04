package com.reco1l.verktex.web

import com.reco1l.verktex.Logger

/**
 * Logs to the browser's console.
 */
class WebLogger : Logger.Implementation {

    override fun i(tag: String, message: String) = consoleLog("I/$tag: $message")

    override fun w(tag: String, message: String) = consoleWarn("W/$tag: $message")

    override fun e(tag: String, message: String, throwable: Throwable?) {
        consoleError("E/$tag: $message" + if (throwable != null) "\n" + throwable.stackTraceToString() else "")
    }
}

private fun consoleLog(message: String): Unit = js("console.log(message)")

private fun consoleWarn(message: String): Unit = js("console.warn(message)")

private fun consoleError(message: String): Unit = js("console.error(message)")

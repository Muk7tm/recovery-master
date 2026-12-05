package com.recoverymaster.app.telemetry

private val NUMBER = Regex("""\+?\d[\d\s\-().]{5,}\d""")
private val EMAIL = Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+""")
private val FAILING_ROW = Regex("""Failing row contains.*""", RegexOption.DOT_MATCHES_ALL)

/**
 * Error text is sent to your database for debugging. It should never carry your data, so
 * phone numbers, e-mail addresses and the row a database error quotes are blanked out.
 */
fun redact(s: String?): String =
    (s ?: "").replace(FAILING_ROW, "Failing row contains <removed>").replace(EMAIL, "<email>").replace(NUMBER, "<num>")

/** Exception class + (cleaned) message + the first stack frames, for the exception and up to 3 causes. */
fun stackOf(t: Throwable): String = buildString {
    var cur: Throwable? = t
    var depth = 0
    while (cur != null && depth < 4) {
        if (depth > 0) append("Caused by: ")
        append(cur.javaClass.name)
        cur.message?.let { append(": ").append(redact(it).take(300)) }
        append('\n')
        cur.stackTrace.take(25).forEach { append("  at ").append(it).append('\n') }
        cur = cur.cause
        depth++
    }
}

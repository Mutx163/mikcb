package com.mutx163.qingyu.infra

object ReportRedactor {
    private val privateKeys = (personalLogFieldKeys + setOf(
        "user", "username", "userId", "account", "accountId", "studentId", "email", "phone", "mobile",
        "password", "passwd", "pwd", "passphrase", "authorization", "proxyAuthorization", "cookie",
        "setCookie", "token", "accessToken", "refreshToken", "idToken", "apiKey", "secret", "clientSecret",
        "jsessionid", "sessionId", "path", "filePath", "address", "\u8d26\u53f7", "\u624b\u673a\u53f7", "\u5bc6\u7801", "\u53e3\u4ee4",
    )).joinToString("|") { it.replace(Regex("([a-z])([A-Z])"), "$1[-_]?$2") }

    private val field = Regex(
        """(?im)(?<![\p{L}\p{N}_-])(["']?(?:$privateKeys)["']?[^\S\r\n]*[:=])[^\r\n]*(?:\r?\n[ \t]+[^\r\n]*)*""",
    )
    private val address = Regex("""(?i)\b(?:https?://|content://|file:/+|intent://|tel:|mailto:|market://)[^\s"'<>]+""")
    private val email = Regex("""(?i)[\w.+%-]+@[\w.-]+\.[a-z]{2,}""")
    private val filePath = Regex("""(?i)(?:\b[A-Z]:[\\/]|/(?:data|storage|sdcard|mnt|home|users)/)[^\r\n"'<>]*""")
    private val bearer = Regex("""(?i)\bBearer[ \t]+[\w.~+/=-]+""")
    private val logKvKey = Regex("""^[A-Za-z_][A-Za-z0-9_]*$""")

    fun redact(text: String): String {
        val withoutFields = field.replace(text) { it.groupValues[1] + "***" }
        val withoutAddresses = address.replace(withoutFields, "***")
        val withoutPaths = filePath.replace(email.replace(withoutAddresses, "***"), "***")
        return bearer.replace(withoutPaths, "Bearer ***")
    }

    /**
     * 结构化日志条目脱敏：逐 key=value 字段判隐私键（如 `detail=skipped` 不会误杀，
     * 只有 `courseName=` / `token=` / `path=` 才整段置 `***`），正文里的 URL / 路径 / 邮箱再走 [redact]。
     */
    private val studentNumber = Regex("""(?<!\d)\d{7,20}(?!\d)""")

    fun redactSensitiveText(text: String): String =
        studentNumber.replace(email.replace(text, "<email>"), "<num>")

    private val inlineSecret = Regex("""(?i)\b(password|passwd|pwd|token|secret|cookie|authorization|api_?key)[=:][^\s&;]+""")

    /** 只脱敏正文中的内联凭据与学号/邮箱，不抹掉已缩成 `scheme://host` 的域名（供日志正文用）。 */
    fun redactMessageBody(text: String): String =
        inlineSecret.replace(redactSensitiveText(text)) { m -> m.value.substringBefore('=') + "=***" }

    fun redactLogEntry(text: String): String {
        val out = StringBuilder()
        var redactContinuation = false
        for (line in text.lines()) {
            val separator = line.indexOf('=')
            val prefix = line.substringBefore('=')
            val isField = separator > 0 && !line.startsWith(' ') && logKvKey.matches(prefix)
            if (isField) {
                redactContinuation = prefix.filter { it.isLetterOrDigit() }.lowercase() in redactedLogKeys
                val value = line.substring(separator + 1)
                val cleaned = if (prefix == "message" || prefix == "detail" || prefix == "msg") redactMessageBody(value) else value
                out.append(prefix).append('=').append(if (redactContinuation) "***" else redact(cleaned)).append('\n')
            } else {
                val indented = line.startsWith("  ")
                val content = if (indented) line.removePrefix("  ") else line
                out.append(if (indented) "  " else "")
                    .append(if (redactContinuation) "***" else redact(content))
                    .append('\n')
            }
        }
        return out.toString().trimEnd('\n')
    }

    private val redactedLogKeys: Set<String> = buildSet {
        addAll(personalLogFieldKeys.map { key -> key.filter { it.isLetterOrDigit() }.lowercase() })
        addAll(listOf("user", "username", "userid", "account", "accountid", "studentid", "email", "phone", "mobile",
            "password", "passwd", "pwd", "passphrase", "authorization", "proxyauthorization", "cookie", "setcookie",
            "token", "accesstoken", "refreshtoken", "idtoken", "apikey", "secret", "clientsecret", "jsessionid", "sessionid",
            "path", "filepath", "address"))
    }
}

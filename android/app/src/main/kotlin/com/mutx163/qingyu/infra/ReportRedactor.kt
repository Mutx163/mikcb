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
    private val address = Regex("""(?i)\b(?:https?://|content://|file:/+)[^\s"'<>]+""")
    private val email = Regex("""(?i)[\w.+%-]+@[\w.-]+\.[a-z]{2,}""")
    private val filePath = Regex("""(?i)(?:\b[A-Z]:[\\/]|/(?:data|storage|sdcard|mnt|home|users)/)[^\r\n"'<>]*""")
    private val bearer = Regex("""(?i)\bBearer[ \t]+[\w.~+/=-]+""")

    fun redact(text: String): String {
        val withoutFields = field.replace(text) { it.groupValues[1] + "***" }
        val withoutAddresses = address.replace(withoutFields, "***")
        val withoutPaths = filePath.replace(email.replace(withoutAddresses, "***"), "***")
        return bearer.replace(withoutPaths, "Bearer ***")
    }
}

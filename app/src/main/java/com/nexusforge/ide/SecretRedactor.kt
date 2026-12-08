package com.nexusforge.ide

object SecretRedactor {

    private val patterns: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)(api[_-]?key|token|secret|password|passwd|auth)\s*[:=]\s*['"]?([A-Za-z0-9_\-.~+/=]{8,})['"]?""") to "$1=[REDACTED]",
        Regex("""(?i)\b(bearer|bot)\s+[A-Za-z0-9_\-.~+/=]{12,}""") to "$1 [REDACTED]",
        Regex("""\b(gh[pousr]_[A-Za-z0-9]{20,}|sk-[A-Za-z0-9]{20,}|AIza[0-9A-Za-z\-_]{30,})\b""") to "[REDACTED_TOKEN]",
        Regex("""-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----""") to "[REDACTED_PRIVATE_KEY]"
    )

    fun redact(input: String): String {
        var output = input
        for ((regex, replacement) in patterns) {
            output = regex.replace(output, replacement)
        }
        return output
    }
}

package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data",
    "return", "if", "else", "when", "for", "while", "do", "break", "continue",
    "import", "package", "private", "public", "internal", "protected", "override",
    "suspend", "inline", "try", "catch", "finally", "throw", "true", "false", "null",
    "def", "async", "await", "yield", "lambda", "from", "as", "with", "pass", "None",
    "const", "let", "function", "export", "default", "switch", "case", "typeof",
    "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE", "JOIN", "ORDER", "BY",
    "select", "from", "where", "insert", "update", "delete", "join", "order", "by"
)

fun highlightCodeSyntax(
    code: String,
    language: String,
    isDarkTheme: Boolean
): AnnotatedString {
    val keywordColor = if (isDarkTheme) Color(0xFFC084FC) else Color(0xFF7C3AED)
    val stringColor = if (isDarkTheme) Color(0xFF34D399) else Color(0xFF059669)
    val commentColor = if (isDarkTheme) Color(0xFF64748B) else Color(0xFF64748B)
    val numberColor = if (isDarkTheme) Color(0xFFFBBF24) else Color(0xFFD97706)
    val typeColor = if (isDarkTheme) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val annotationColor = if (isDarkTheme) Color(0xFFF472B6) else Color(0xFFDB2777)

    val langLower = language.lowercase()
    val hashCommentLang = langLower in setOf("python", "py", "bash", "sh", "yaml", "yml")

    return buildAnnotatedString {
        var i = 0
        val n = code.length
        while (i < n) {
            val ch = code[i]
            when {
                // Line comment // or #
                (ch == '/' && i + 1 < n && code[i + 1] == '/') ||
                    (hashCommentLang && ch == '#') -> {
                    val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                    withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }
                // Block comment /* ... */
                ch == '/' && i + 1 < n && code[i + 1] == '*' -> {
                    val end = code.indexOf("*/", i + 2).let { if (it == -1) n else it + 2 }
                    withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }
                // String literals "..." or '...'
                ch == '"' || ch == '\'' -> {
                    val quote = ch
                    var j = i + 1
                    while (j < n) {
                        if (code[j] == '\\' && j + 1 < n) {
                            j += 2
                        } else if (code[j] == quote) {
                            j++
                            break
                        } else {
                            j++
                        }
                    }
                    withStyle(SpanStyle(color = stringColor)) {
                        append(code.substring(i, j))
                    }
                    i = j
                }
                // Annotations @Composable, @Keep, etc.
                ch == '@' && i + 1 < n && code[i + 1].isLetter() -> {
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                    withStyle(SpanStyle(color = annotationColor)) {
                        append(code.substring(i, j))
                    }
                    i = j
                }
                // Numbers
                ch.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit()) -> {
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                    withStyle(SpanStyle(color = numberColor)) {
                        append(code.substring(i, j))
                    }
                    i = j
                }
                // Identifiers, keywords, and PascalCase types
                ch.isLetter() || ch == '_' -> {
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                    val word = code.substring(i, j)
                    when {
                        word in CODE_KEYWORDS -> withStyle(
                            SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold)
                        ) { append(word) }
                        word.first().isUpperCase() && word.any { it.isLowerCase() } -> withStyle(
                            SpanStyle(color = typeColor)
                        ) { append(word) }
                        else -> append(word)
                    }
                    i = j
                }
                else -> {
                    append(ch)
                    i++
                }
            }
        }
    }
}

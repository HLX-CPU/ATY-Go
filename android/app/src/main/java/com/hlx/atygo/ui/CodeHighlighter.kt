package com.hlx.atygo.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Lightweight zero-dependency syntax highlighter adapted from AntigravityMobile.
 * Highlights keywords, annotations, strings, line/block comments, and numbers cleanly
 * in both Warm Porcelain Light and Soft Charcoal Dark modes.
 */
internal data class AtyCodeSyntaxPalette(
    val base: Color,
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val annotation: Color,
)

internal fun currentCodeSyntaxPalette(isDark: Boolean): AtyCodeSyntaxPalette = if (isDark) {
    AtyCodeSyntaxPalette(
        base = Color(0xFFE4E4E7),
        keyword = Color(0xFFC084FC),
        string = Color(0xFF4ADE80),
        comment = Color(0xFF71717A),
        number = Color(0xFF38BDF8),
        annotation = Color(0xFFFBBF24),
    )
} else {
    AtyCodeSyntaxPalette(
        base = Color(0xFF1F2937),
        keyword = Color(0xFF7C3AED),
        string = Color(0xFF047857),
        comment = Color(0xFF6B7280),
        number = Color(0xFF0284C7),
        annotation = Color(0xFFB45309),
    )
}

private val CODE_KEYWORDS = setOf(
    "abstract", "as", "async", "await", "bool", "boolean", "break", "case", "catch", "class",
    "const", "continue", "data", "def", "default", "do", "double", "elif", "else",
    "enum", "export", "extends", "false", "final", "finally", "float", "fn", "for",
    "from", "fun", "function", "if", "implements", "import", "in", "int", "interface",
    "internal", "is", "lambda", "let", "new", "nil", "none", "null", "object", "override",
    "package", "pass", "private", "protected", "public", "raise", "return", "sealed",
    "self", "static", "str", "string", "struct", "super", "suspend", "switch", "then",
    "this", "throw", "true", "try", "type", "typeof", "val", "var", "void", "when",
    "while", "with", "yield", "True", "False", "None",
)

private val CODE_IDENT = Regex("[A-Za-z_][A-Za-z0-9_]*")

internal fun highlightCodeSyntax(
    code: String,
    palette: AtyCodeSyntaxPalette,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = code.length
    while (i < n) {
        val c = code[i]
        when {
            // Line comment //
            c == '/' && i + 1 < n && code[i + 1] == '/' -> {
                val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                    append(code.substring(i, end))
                }
                i = end
            }
            // Hash comment #
            c == '#' -> {
                val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                    append(code.substring(i, end))
                }
                i = end
            }
            // Block comment /* ... */
            c == '/' && i + 1 < n && code[i + 1] == '*' -> {
                val close = code.indexOf("*/", i + 2)
                val end = if (close == -1) n else close + 2
                withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                    append(code.substring(i, end))
                }
                i = end
            }
            // Annotations / decorators @Name
            c == '@' && i + 1 < n && (code[i + 1].isLetter() || code[i + 1] == '_') -> {
                val m = CODE_IDENT.matchAt(code, i + 1)
                if (m != null) {
                    val end = m.range.last + 1
                    withStyle(SpanStyle(color = palette.annotation)) {
                        append(code.substring(i, end))
                    }
                    i = end
                } else {
                    withStyle(SpanStyle(color = palette.base)) { append(c) }
                    i++
                }
            }
            // Strings
            c == '"' || c == '\'' || c == '`' -> {
                val end = findStringEnd(code, i, c)
                withStyle(SpanStyle(color = palette.string)) {
                    append(code.substring(i, end))
                }
                i = end
            }
            // Numbers
            c.isDigit() -> {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_' || code[j] == 'x')) j++
                withStyle(SpanStyle(color = palette.number)) {
                    append(code.substring(i, j))
                }
                i = j
            }
            // Identifiers & keywords
            c.isLetter() || c == '_' -> {
                val m = CODE_IDENT.matchAt(code, i)
                if (m != null) {
                    val word = m.value
                    if (word in CODE_KEYWORDS) {
                        withStyle(SpanStyle(color = palette.keyword, fontWeight = FontWeight.Medium)) {
                            append(word)
                        }
                    } else {
                        withStyle(SpanStyle(color = palette.base)) { append(word) }
                    }
                    i = m.range.last + 1
                } else {
                    withStyle(SpanStyle(color = palette.base)) { append(c) }
                    i++
                }
            }
            else -> {
                withStyle(SpanStyle(color = palette.base)) { append(c) }
                i++
            }
        }
    }
}

private fun findStringEnd(code: String, start: Int, quote: Char): Int {
    var j = start + 1
    val n = code.length
    while (j < n) {
        val ch = code[j]
        if (ch == '\\') {
            j += 2
            continue
        }
        if (ch == quote) return j + 1
        if (quote != '`' && ch == '\n') return j
        j++
    }
    return n
}

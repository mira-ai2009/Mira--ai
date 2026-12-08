package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

private sealed interface MarkdownBlock {
    data class TextBlock(val lines: List<String>) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
}

@Composable
fun MarkdownMessageContent(
    content: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    val blocks = remember(content) { parseMarkdownBlocks(content) }

    SelectionContainer {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.CodeBlock -> CodeBlockCard(
                        language = block.language,
                        code = block.code
                    )

                    is MarkdownBlock.TextBlock -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            block.lines.forEach { line ->
                                MarkdownLine(line = line, textColor = textColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(language: String, code: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = language.ifBlank { "code" }.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy code",
                        tint = if (copied) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                val highlighted = remember(code, language, isDark) {
                    highlightCodeSyntax(code, language, isDark)
                }
                Text(
                    text = highlighted,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun MarkdownLine(line: String, textColor: Color) {
    val trimmed = line.trimStart()
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val primary = MaterialTheme.colorScheme.primary

    when {
        trimmed.isEmpty() -> Box(modifier = Modifier.padding(vertical = 2.dp))
        trimmed.startsWith("### ") -> Text(
            text = formatInlineMarkdown(trimmed.removePrefix("### "), primary, codeBg),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = textColor
        )
        trimmed.startsWith("## ") -> Text(
            text = formatInlineMarkdown(trimmed.removePrefix("## "), primary, codeBg),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = textColor
        )
        trimmed.startsWith("# ") -> Text(
            text = formatInlineMarkdown(trimmed.removePrefix("# "), primary, codeBg),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = textColor
        )
        trimmed.startsWith("> ") -> Surface(
            color = primary.copy(alpha = 0.08f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, primary.copy(alpha = 0.25f))
        ) {
            Text(
                text = formatInlineMarkdown(trimmed.removePrefix("> "), primary, codeBg),
                style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                color = textColor.copy(alpha = 0.9f),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = "•",
                style = MaterialTheme.typography.bodyLarge,
                color = primary
            )
            Text(
                text = formatInlineMarkdown(trimmed.drop(2), primary, codeBg),
                style = MaterialTheme.typography.bodyLarge,
                color = textColor
            )
        }
        Regex("^\\d+\\.\\s+.*").matches(trimmed) -> {
            val dotIdx = trimmed.indexOf(". ")
            val number = trimmed.substring(0, dotIdx + 1)
            val body = trimmed.substring(dotIdx + 2)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = primary
                )
                Text(
                    text = formatInlineMarkdown(body, primary, codeBg),
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor
                )
            }
        }
        else -> Text(
            text = formatInlineMarkdown(line, primary, codeBg),
            style = MaterialTheme.typography.bodyLarge,
            color = textColor
        )
    }
}

private fun formatInlineMarkdown(
    text: String,
    accentColor: Color,
    codeBgColor: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end != -1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            background = codeBgColor,
                            color = accentColor,
                            fontSize = 13.sp
                        )
                    ) {
                        append(" ${text.substring(i + 1, end)} ")
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '*' && (i + 1 < text.length && text[i + 1] != ' ') -> {
                val end = text.indexOf('*', i + 1)
                if (end != -1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '[' -> {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket != -1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen != -1) {
                        val label = text.substring(i + 1, closeBracket)
                        withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Medium)) {
                            append(label)
                        }
                        i = closeParen + 1
                        continue
                    }
                }
                append(text[i])
                i++
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

private fun parseMarkdownBlocks(content: String): List<MarkdownBlock> {
    val lines = content.replace("\r\n", "\n").split("\n")
    val result = mutableListOf<MarkdownBlock>()
    val textBuffer = mutableListOf<String>()
    val codeBuffer = mutableListOf<String>()
    var inCode = false
    var codeLang = ""

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (!inCode) {
                if (textBuffer.isNotEmpty()) {
                    result.add(MarkdownBlock.TextBlock(textBuffer.toList()))
                    textBuffer.clear()
                }
                inCode = true
                codeLang = trimmed.removePrefix("```").trim()
                codeBuffer.clear()
            } else {
                result.add(MarkdownBlock.CodeBlock(codeLang, codeBuffer.joinToString("\n")))
                inCode = false
                codeLang = ""
                codeBuffer.clear()
            }
        } else if (inCode) {
            codeBuffer.add(line)
        } else {
            textBuffer.add(line)
        }
    }
    if (inCode && codeBuffer.isNotEmpty()) {
        result.add(MarkdownBlock.CodeBlock(codeLang, codeBuffer.joinToString("\n")))
    }
    if (textBuffer.isNotEmpty()) {
        result.add(MarkdownBlock.TextBlock(textBuffer.toList()))
    }
    return result
}

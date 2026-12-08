package com.example

import com.example.ai.tools.MiraToolEngine
import com.example.data.model.ChatMessage
import com.example.export.ConversationExporter
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiraToolEngineTest {

    @Test
    fun calculator_evaluatesArithmeticAndFunctionsCorrectly() {
        val result = MiraToolEngine.evaluateMathFormatted("(184 * 27) + sqrt(2025)")
        assertEquals("5013", result.getOrNull())
    }

    @Test
    fun calculator_evaluatesExponentsAndDecimals() {
        val result = MiraToolEngine.evaluateMathFormatted("2^5 + 3.5 * 2")
        assertEquals("39", result.getOrNull())
    }

    @Test
    fun calculator_handlesDivisionByZeroGracefully() {
        val result = MiraToolEngine.evaluateMathFormatted("10 / 0")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Division by zero") == true)
    }

    @Test
    fun docxExtractor_parsesParagraphsAndTabsFromDocumentXml() {
        val docXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:r><w:t>Quarterly Report</w:t></w:r>
                  <w:r><w:tab/><w:t>2026</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:t>Revenue grew by 24% &amp; churn fell.</w:t></w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(docXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val extracted = MiraToolEngine.extractDocxText(baos.toByteArray())
        assertTrue(extracted.contains("Quarterly Report\t2026"))
        assertTrue(extracted.contains("Revenue grew by 24% & churn fell."))
    }

    @Test
    fun docxExtractor_returnsEmptyForInvalidArchive() {
        val extracted = MiraToolEngine.extractDocxText("not a zip".toByteArray())
        assertEquals("", extracted)
    }

    @Test
    fun conversationExporter_formatsTranscriptAndSafeFilename() {
        val filename = ConversationExporter.buildExportFilename("Kotlin & Compose Plan!", "pdf")
        assertTrue(filename.startsWith("kotlin-compose-plan-"))
        assertTrue(filename.endsWith(".pdf"))
        assertFalse(filename.contains(" "))

        val messages = listOf(
            ChatMessage(id = "1", role = "user", content = "Calculate 2 + 2"),
            ChatMessage(
                id = "2",
                role = "model",
                content = "The result is 4.",
                toolsUsed = listOf("Calculator")
            )
        )
        val txt = ConversationExporter.formatAsTxt("Math Check", messages)
        assertTrue(txt.contains("MIRA AI — Conversation Transcript"))
        assertTrue(txt.contains("Title: Math Check"))
        assertTrue(txt.contains("[You]"))
        assertTrue(txt.contains("[MIRA AI]"))
        assertTrue(txt.contains("Tools used: Calculator"))
        assertTrue(txt.contains("The result is 4."))
    }
}

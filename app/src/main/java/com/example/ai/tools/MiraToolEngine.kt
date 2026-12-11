package com.example.ai.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class ToolExecutionResult(
    val toolName: String,
    val summaryJson: String
)

sealed interface LoadedAttachmentPayload {
    data class ImagePayload(val bitmap: Bitmap, val displayName: String) : LoadedAttachmentPayload
    data class BinaryDocumentPayload(
        val bytes: ByteArray,
        val mimeType: String,
        val displayName: String
    ) : LoadedAttachmentPayload

    data class TextDocumentPayload(
        val textContent: String,
        val displayName: String
    ) : LoadedAttachmentPayload
}

class MiraToolEngine(private val context: Context) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun searchWeb(query: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().take(200)
        if (cleanQuery.isEmpty()) {
            return@withContext ToolExecutionResult(
                "web_search",
                JSONObject().put("error", "Search query was empty.").toString()
            )
        }
        val resultsArray = org.json.JSONArray()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")

        // 1. Query DuckDuckGo Instant Answer API
        runCatching {
            val ddgReq = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
                .header("User-Agent", "MiraAI-Android/1.0")
                .build()
            httpClient.newCall(ddgReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val abstractText = json.optString("AbstractText").trim()
                    val abstractUrl = json.optString("AbstractURL").trim()
                    val heading = json.optString("Heading").trim()
                    if (abstractText.isNotEmpty()) {
                        resultsArray.put(
                            JSONObject()
                                .put("source", "DuckDuckGo")
                                .put("title", heading.ifEmpty { cleanQuery })
                                .put("snippet", abstractText)
                                .put("url", abstractUrl)
                        )
                    }
                    val related = json.optJSONArray("RelatedTopics")
                    if (related != null) {
                        for (i in 0 until minOf(related.length(), 3)) {
                            val item = related.optJSONObject(i) ?: continue
                            val text = item.optString("Text").trim()
                            val firstUrl = item.optString("FirstURL").trim()
                            if (text.isNotEmpty()) {
                                resultsArray.put(
                                    JSONObject()
                                        .put("source", "DuckDuckGo Related")
                                        .put("snippet", text)
                                        .put("url", firstUrl)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Query Wikipedia Search API for live encyclopedic & current topic results
        runCatching {
            val wikiReq = Request.Builder()
                .url("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&utf8=&format=json&srlimit=4")
                .header("User-Agent", "MiraAI-Android/1.0")
                .build()
            httpClient.newCall(wikiReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val searchArr = json.optJSONObject("query")?.optJSONArray("search")
                    if (searchArr != null) {
                        for (i in 0 until searchArr.length()) {
                            val obj = searchArr.optJSONObject(i) ?: continue
                            val title = obj.optString("title")
                            val rawSnippet = obj.optString("snippet")
                                .replace(Regex("<[^>]*>"), "")
                                .replace("&quot;", "\"")
                                .replace("&amp;", "&")
                                .trim()
                            if (title.isNotEmpty()) {
                                val slug = URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                                resultsArray.put(
                                    JSONObject()
                                        .put("source", "Wikipedia")
                                        .put("title", title)
                                        .put("snippet", rawSnippet)
                                        .put("url", "https://en.wikipedia.org/wiki/$slug")
                                )
                            }
                        }
                    }
                }
            }
        }

        val payload = JSONObject()
            .put("query", cleanQuery)
            .put("resultCount", resultsArray.length())
            .put("results", resultsArray)
        ToolExecutionResult("web_search", payload.toString())
    }

    suspend fun getWeather(location: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        val cleanLocation = location.trim().take(120)
        if (cleanLocation.isEmpty()) {
            return@withContext ToolExecutionResult(
                "get_weather",
                JSONObject().put("error", "Location cannot be empty.").toString()
            )
        }
        val encoded = URLEncoder.encode(cleanLocation, "UTF-8")
        val resultJson = runCatching {
            val geoReq = Request.Builder()
                .url("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json")
                .header("User-Agent", "MiraAI-Android/1.0")
                .build()
            var lat = 0.0
            var lon = 0.0
            var resolvedName = cleanLocation
            var country = ""
            var found = false

            httpClient.newCall(geoReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val first = json.optJSONArray("results")?.optJSONObject(0)
                    if (first != null) {
                        lat = first.getDouble("latitude")
                        lon = first.getDouble("longitude")
                        resolvedName = first.optString("name", cleanLocation)
                        country = first.optString("country", "")
                        found = true
                    }
                }
            }

            if (!found) {
                return@runCatching JSONObject()
                    .put("error", "Could not find coordinates for '$cleanLocation'.")
            }

            val weatherUrl =
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2"
            val weatherReq = Request.Builder()
                .url(weatherUrl)
                .header("User-Agent", "MiraAI-Android/1.0")
                .build()

            httpClient.newCall(weatherReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching JSONObject()
                        .put("error", "Weather service returned HTTP ${resp.code}.")
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val current = json.optJSONObject("current")
                val daily = json.optJSONObject("daily")
                val weatherCode = current?.optInt("weather_code", -1) ?: -1
                JSONObject()
                    .put("location", if (country.isNotBlank()) "$resolvedName, $country" else resolvedName)
                    .put("temperatureCelsius", current?.optDouble("temperature_2m"))
                    .put("feelsLikeCelsius", current?.optDouble("apparent_temperature"))
                    .put("humidityPercent", current?.optInt("relative_humidity_2m"))
                    .put("windSpeedKmh", current?.optDouble("wind_speed_10m"))
                    .put("condition", describeWeatherCode(weatherCode))
                    .put("todayHighCelsius", daily?.optJSONArray("temperature_2m_max")?.optDouble(0))
                    .put("todayLowCelsius", daily?.optJSONArray("temperature_2m_min")?.optDouble(0))
                    .put("timezone", json.optString("timezone", "UTC"))
            }
        }.getOrElse { err ->
            JSONObject().put("error", err.localizedMessage ?: "Failed to fetch live weather.")
        }

        ToolExecutionResult("get_weather", resultJson.toString())
    }

    fun calculateMath(expression: String): ToolExecutionResult =
        evaluateMathExpression(expression)

    fun getDateTimeInfo(timezoneId: String?): ToolExecutionResult =
        buildDateTimeInfo(timezoneId)

    companion object {
        fun evaluateMathFormatted(expression: String): Result<String> = runCatching {
            val clean = expression.trim().take(300)
            val value = MathParser(clean).parse()
            if (value % 1.0 == 0.0 && abs(value) < 1e15) {
                value.toLong().toString()
            } else {
                String.format(Locale.US, "%.8f", value).trimEnd('0').trimEnd('.')
            }
        }

        fun evaluateMathExpression(expression: String): ToolExecutionResult {
            val clean = expression.trim().take(300)
            val json = evaluateMathFormatted(clean).fold(
                onSuccess = { formatted ->
                    JSONObject()
                        .put("expression", clean)
                        .put("result", formatted)
                        .put("numericValue", formatted.toDoubleOrNull() ?: 0.0)
                },
                onFailure = { err ->
                    JSONObject()
                        .put("expression", clean)
                        .put("error", err.message ?: "Invalid mathematical expression")
                }
            )
            return ToolExecutionResult("calculator", json.toString())
        }

        fun buildDateTimeInfo(timezoneId: String?): ToolExecutionResult {
            val now = Date()
            val targetZone = if (!timezoneId.isNullOrBlank()) {
                TimeZone.getTimeZone(timezoneId.trim())
            } else {
                TimeZone.getDefault()
            }
            val dateFmt = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).apply {
                timeZone = targetZone
            }
            val timeFmt = SimpleDateFormat("hh:mm:ss a z", Locale.US).apply {
                timeZone = targetZone
            }
            val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
                timeZone = targetZone
            }
            val json = JSONObject()
                .put("timezone", targetZone.id)
                .put("date", dateFmt.format(now))
                .put("time", timeFmt.format(now))
                .put("iso8601", isoFmt.format(now))
            return ToolExecutionResult("datetime", json.toString())
        }

        fun extractDocxText(bytes: ByteArray): String = runCatching {
            var documentXmlBytes: ByteArray? = null
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == "word/document.xml") {
                        documentXmlBytes = zis.readBytes()
                        break
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            val xmlBytes = documentXmlBytes ?: return@runCatching ""
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
            val paragraphs = doc.getElementsByTagNameNS("*", "p")
            val sb = StringBuilder()
            for (i in 0 until paragraphs.length) {
                val pElem = paragraphs.item(i) as? Element ?: continue
                val pText = StringBuilder()
                val children = pElem.getElementsByTagName("*")
                for (j in 0 until children.length) {
                    val node = children.item(j)
                    when (node.localName ?: node.nodeName.substringAfter(':')) {
                        "t" -> pText.append(node.textContent.orEmpty())
                        "tab" -> pText.append('\t')
                        "br" -> pText.append('\n')
                    }
                }
                val line = pText.toString().trimEnd()
                if (line.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append("\n\n")
                    sb.append(line)
                }
            }
            sb.toString()
        }.getOrDefault("")
    }

    private fun readStreamCapped(uri: Uri, maxBytes: Int): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16_384)
                var total = 0
                while (total < maxBytes) {
                    val toRead = minOf(chunk.size, maxBytes - total)
                    val read = stream.read(chunk, 0, toRead)
                    if (read <= 0) break
                    buffer.write(chunk, 0, read)
                    total += read
                }
                buffer.toByteArray()
            }
        }.getOrNull()
    }

    suspend fun loadAttachment(uriString: String, displayName: String, mimeType: String, isImage: Boolean): LoadedAttachmentPayload? =
        withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(uriString)
                val resolver = context.contentResolver
                if (isImage) {
                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    val decodedBounds = runCatching {
                        resolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, boundsOpts)
                            boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0
                        }
                    }.getOrDefault(false)

                    val maxDim = 1536
                    var sampleSize = 1
                    if (decodedBounds == true) {
                        while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                            sampleSize *= 2
                        }
                    }
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    val bitmap = resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOpts)
                    } ?: return@withContext null
                    return@withContext LoadedAttachmentPayload.ImagePayload(bitmap, displayName)
                }

                val cappedBytes = readStreamCapped(uri, 15 * 1024 * 1024) ?: return@withContext null
                val lowerName = displayName.lowercase(Locale.US)
                val isDocx = mimeType == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ||
                    lowerName.endsWith(".docx")

                if (isDocx) {
                    val extracted = extractDocxText(cappedBytes).ifBlank {
                        "Could not extract readable text from DOCX file '$displayName'."
                    }
                    return@withContext LoadedAttachmentPayload.TextDocumentPayload(
                        textContent = extracted.take(80_000),
                        displayName = displayName
                    )
                }

                val isTextLike = mimeType.startsWith("text/") ||
                    mimeType == "application/json" ||
                    lowerName.endsWith(".txt") ||
                    lowerName.endsWith(".md") ||
                    lowerName.endsWith(".csv") ||
                    lowerName.endsWith(".json") ||
                    lowerName.endsWith(".kt") ||
                    lowerName.endsWith(".java") ||
                    lowerName.endsWith(".py") ||
                    lowerName.endsWith(".js") ||
                    lowerName.endsWith(".ts") ||
                    lowerName.endsWith(".xml") ||
                    lowerName.endsWith(".html") ||
                    lowerName.endsWith(".log") ||
                    lowerName.endsWith(".yaml") ||
                    lowerName.endsWith(".yml")

                if (isTextLike) {
                    val text = cappedBytes.decodeToString().take(80_000)
                    LoadedAttachmentPayload.TextDocumentPayload(text, displayName)
                } else {
                    val resolvedMime = if (mimeType.isBlank() || mimeType == "application/octet-stream") {
                        "application/pdf"
                    } else {
                        mimeType
                    }
                    LoadedAttachmentPayload.BinaryDocumentPayload(cappedBytes, resolvedMime, displayName)
                }
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: Exception) {
                null
            }
        }

    fun tryLocalOfflineToolReply(prompt: String): Pair<String, String>? {
        val trimmed = prompt.trim()
        val lower = trimmed.lowercase(Locale.US)
        if (lower.contains("time") || lower.contains("date") || lower.contains("today")) {
            val now = Date()
            val dateStr = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(now)
            val timeStr = SimpleDateFormat("hh:mm a z", Locale.US).format(now)
            return "Offline Date & Time" to
                "Here is your device's current local date and time:\n\n- **Date:** $dateStr\n- **Time:** $timeStr"
        }

        val cleanedMath = lower
            .removePrefix("calculate")
            .removePrefix("solve")
            .removePrefix("compute")
            .removePrefix("what is")
            .trim()
            .trimEnd('?')
        if (cleanedMath.isNotBlank() && cleanedMath.any { it.isDigit() }) {
            val mathRes = evaluateMathFormatted(cleanedMath)
            if (mathRes.isSuccess) {
                val answer = mathRes.getOrThrow()
                return "Offline Calculator" to
                    "Computed locally without internet:\n\n```\n$cleanedMath = $answer\n```"
            }
        }
        return null
    }

    fun resolveFileMetadata(uri: Uri, fallbackName: String): Pair<String, Long> {
        var name = fallbackName
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: fallbackName
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun describeWeatherCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2, 3 -> "Partly cloudy"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Variable conditions"
    }
}

private class MathParser(private val input: String) {
    private var pos = -1
    private var ch = 0

    private fun nextChar() {
        pos++
        ch = if (pos < input.length) input[pos].code else -1
    }

    private fun eat(charToEat: Int): Boolean {
        while (ch == ' '.code) nextChar()
        if (ch == charToEat) {
            nextChar()
            return true
        }
        return false
    }

    fun parse(): Double {
        nextChar()
        val x = parseExpression()
        if (pos < input.length) throw IllegalArgumentException("Unexpected character: '${ch.toChar()}'")
        return x
    }

    private fun parseExpression(): Double {
        var x = parseTerm()
        while (true) {
            x = when {
                eat('+'.code) -> x + parseTerm()
                eat('-'.code) -> x - parseTerm()
                else -> return x
            }
        }
    }

    private fun parseTerm(): Double {
        var x = parseFactor()
        while (true) {
            x = when {
                eat('*'.code) -> x * parseFactor()
                eat('/'.code) -> {
                    val denom = parseFactor()
                    if (denom == 0.0) throw IllegalArgumentException("Division by zero")
                    x / denom
                }
                eat('%'.code) -> x % parseFactor()
                else -> return x
            }
        }
    }

    private fun parseFactor(): Double {
        if (eat('+'.code)) return parseFactor()
        if (eat('-'.code)) return -parseFactor()
        var x: Double
        val startPos = pos
        if (eat('('.code)) {
            x = parseExpression()
            if (!eat(')'.code)) throw IllegalArgumentException("Missing closing parenthesis")
        } else if (ch in '0'.code..'9'.code || ch == '.'.code) {
            while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
            x = input.substring(startPos, pos).toDouble()
        } else if (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code) {
            while (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code) nextChar()
            val func = input.substring(startPos, pos).lowercase(Locale.US)
            x = when (func) {
                "pi" -> PI
                "e" -> kotlin.math.E
                else -> {
                    val arg = parseFactor()
                    when (func) {
                        "sqrt" -> sqrt(arg)
                        "sin" -> sin(Math.toRadians(arg))
                        "cos" -> cos(Math.toRadians(arg))
                        "tan" -> tan(Math.toRadians(arg))
                        "log" -> log10(arg)
                        "ln" -> ln(arg)
                        "abs" -> abs(arg)
                        else -> throw IllegalArgumentException("Unknown function: $func")
                    }
                }
            }
        } else {
            throw IllegalArgumentException("Unexpected expression token")
        }
        if (eat('^'.code)) x = x.pow(parseFactor())
        return x
    }
}

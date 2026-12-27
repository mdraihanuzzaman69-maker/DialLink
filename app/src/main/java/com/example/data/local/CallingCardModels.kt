package com.example.data.local

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

data class CallingCardTheme(
    val id: Int,
    val name: String,
    val topColor: Color,
    val bottomColor: Color,
    val accentColor: Color
)

val CallingCardThemes: List<CallingCardTheme> = listOf(
    CallingCardTheme(0, "Ocean Blue", Color(0xFF1D4ED8), Color(0xFF0B1F4D), Color(0xFF93C5FD)),
    CallingCardTheme(1, "Emerald", Color(0xFF047857), Color(0xFF052E22), Color(0xFF6EE7B7)),
    CallingCardTheme(2, "Periwinkle", Color(0xFF4F46E5), Color(0xFF1E1B4B), Color(0xFFA5B4FC)),
    CallingCardTheme(3, "Sunset", Color(0xFFC2410C), Color(0xFF431407), Color(0xFFFDBA74)),
    CallingCardTheme(4, "Berry", Color(0xFFBE185D), Color(0xFF4C0519), Color(0xFFF9A8D4)),
    CallingCardTheme(5, "Teal Mist", Color(0xFF0F766E), Color(0xFF042F2E), Color(0xFF5EEAD4)),
    CallingCardTheme(6, "Slate Pro", Color(0xFF334155), Color(0xFF0F172A), Color(0xFFCBD5E1)),
    CallingCardTheme(7, "Royal Plum", Color(0xFF7E22CE), Color(0xFF2E1065), Color(0xFFD8B4FE))
)

/**
 * Custom full-screen Calling Card style attached to either a contact phone number
 * or the user's own Dial Sip identity ("me").
 */
data class CallingCard(
    val key: String,
    val displayName: String,
    val subtitle: String = "",
    val themeId: Int = 0,
    val fontStyle: Int = 0, // 0 = Clean Sans, 1 = Bold Display, 2 = Mono
    val photoUri: String = ""
) {
    val theme: CallingCardTheme
        get() = CallingCardThemes.getOrElse(themeId) { CallingCardThemes.first() }
}

object CallingCardCodec {
    const val MY_CARD_KEY = "me"

    fun normalizeCardKey(rawPhone: String): String {
        val trimmed = rawPhone.trim()
        if (trimmed.equals(MY_CARD_KEY, ignoreCase = true)) return MY_CARD_KEY
        val digits = trimmed.filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else digits.ifEmpty { trimmed.lowercase() }
    }

    fun encode(map: Map<String, CallingCard>): String {
        val arr = JSONArray()
        map.values.forEach { card ->
            val obj = JSONObject()
                .put("k", card.key)
                .put("n", card.displayName)
                .put("s", card.subtitle)
                .put("t", card.themeId)
                .put("f", card.fontStyle)
                .put("p", card.photoUri)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(raw: String?): Map<String, CallingCard> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val result = LinkedHashMap<String, CallingCard>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("k").trim()
                if (key.isEmpty()) continue
                result[key] = CallingCard(
                    key = key,
                    displayName = obj.optString("n"),
                    subtitle = obj.optString("s"),
                    themeId = obj.optInt("t", 0).coerceIn(0, CallingCardThemes.lastIndex),
                    fontStyle = obj.optInt("f", 0).coerceIn(0, 2),
                    photoUri = obj.optString("p")
                )
            }
            result
        }.getOrDefault(emptyMap())
    }
}

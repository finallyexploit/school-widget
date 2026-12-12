package dev.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Lesson(val start: Int, val end: Int, val subject: String) {
    val length: Int get() = (end - start).coerceAtLeast(0)

    fun label(): String = if (subject.isBlank()) "Урок" else subject
}

object Schedule {
    private val LINE = Regex("""^(\d{1,2})[:.](\d{2})\s*[-–—]\s*(\d{1,2})[:.](\d{2})\s*(.*)$""")

    /** Пример сетки звонков: 8 уроков с переменами. Меняется в приложении. */
    private val BELL = listOf(
        8 * 60 + 30 to 9 * 60 + 15,
        9 * 60 + 25 to 10 * 60 + 10,
        10 * 60 + 25 to 11 * 60 + 10,
        11 * 60 + 30 to 12 * 60 + 15,
        12 * 60 + 30 to 13 * 60 + 15,
        13 * 60 + 25 to 14 * 60 + 10,
        14 * 60 + 20 to 15 * 60 + 5,
        15 * 60 + 15 to 16 * 60 + 0,
    )

    /** Шесть уроков в будни — только время, без предметов. */
    private const val LESSONS_PER_DAY = 6

    fun defaults(): Map<Int, List<Lesson>> {
        val out = HashMap<Int, List<Lesson>>()
        for (day in 1..7) {
            val count = if (day <= 5) LESSONS_PER_DAY else 0
            out[day] = (0 until count).map { index ->
                val (start, end) = BELL[index]
                Lesson(start, end, "")
            }
        }
        return out
    }

    fun load(context: Context): Map<Int, List<Lesson>> {
        val raw = Prefs.sp(context).getString(Prefs.SCHEDULE, null) ?: return defaults()
        return try {
            val root = JSONObject(raw)
            val out = HashMap<Int, List<Lesson>>()
            for (day in 1..7) {
                val arr = root.optJSONArray(day.toString()) ?: continue
                val list = ArrayList<Lesson>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val s = o.optInt("s", -1)
                    val e = o.optInt("e", -1)
                    if (s in 0..1439 && e > s) list.add(Lesson(s, e, o.optString("n", "")))
                }
                out[day] = list.sortedBy { it.start }
            }
            out
        } catch (t: Throwable) {
            defaults()
        }
    }

    fun forDay(context: Context, day: Int): List<Lesson> = load(context)[day] ?: emptyList()

    fun save(context: Context, byDay: Map<Int, List<Lesson>>) {
        val root = JSONObject()
        for (day in 1..7) {
            val arr = JSONArray()
            byDay[day]?.forEach { lesson ->
                arr.put(
                    JSONObject()
                        .put("s", lesson.start)
                        .put("e", lesson.end)
                        .put("n", lesson.subject)
                )
            }
            root.put(day.toString(), arr)
        }
        Prefs.sp(context).edit().putString(Prefs.SCHEDULE, root.toString()).apply()
    }

    fun parseDay(text: String): List<Lesson> {
        val out = ArrayList<Lesson>()
        text.split('\n').forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            val match = LINE.find(line) ?: return@forEach
            val h1 = match.groupValues[1].toIntOrNull() ?: return@forEach
            val m1 = match.groupValues[2].toIntOrNull() ?: return@forEach
            val h2 = match.groupValues[3].toIntOrNull() ?: return@forEach
            val m2 = match.groupValues[4].toIntOrNull() ?: return@forEach
            if (h1 > 23 || h2 > 23 || m1 > 59 || m2 > 59) return@forEach
            val start = h1 * 60 + m1
            val end = h2 * 60 + m2
            if (end <= start) return@forEach
            out.add(Lesson(start, end, match.groupValues[5].trim()))
        }
        return out.sortedBy { it.start }
    }

    fun toText(lessons: List<Lesson>): String = lessons.joinToString("\n") { lesson ->
        val subject = if (lesson.subject.isBlank()) "" else " " + lesson.subject
        Fmt.hhmm(lesson.start) + "-" + Fmt.hhmm(lesson.end) + subject
    }
}

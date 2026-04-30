package com.alex.skatingschedule

import java.text.SimpleDateFormat
import java.util.*

class ScheduleParser {

    companion object {
        val STANDARD_LESSONS = listOf(
            "",  // Пустое значение для выходных
            "лёд",
            "лёд ст",
            "лёд мл",
            "офп",
            "офп ст",
            "офп мл",
            "сфп",
            "сфп ст",
            "сфп мл",
            "хор",
            "хор ст",
            "хор мл",
            "растяжка",
            "растяжка ст",
            "растяжка мл"
        )

        private val LESSON_MAPPING = mapOf(
            "лёд" to "лёд",
            "лед" to "лёд",
            "лёд ст" to "лёд ст",
            "лед ст" to "лёд ст",
            "лёд мл" to "лёд мл",
            "лед мл" to "лёд мл",
            "офп" to "офп",
            "сфп" to "сфп",
            "хор" to "хор",
            "растяжка" to "растяжка",
            "раст" to "растяжка",
            "растяжка ст" to "растяжка ст",
            "раст ст" to "растяжка ст",
            "растяжка мл" to "растяжка мл",
            "раст мл" to "растяжка мл"
        )
    }

    fun parse(inputText: String): List<ScheduleItem> {
        val items = mutableListOf<ScheduleItem>()
        val lines = inputText.trim().lines()

        val dateRangeMatch = Regex("""(\d{2})\.(\d{2})-(\d{2})\.(\d{2})""").find(lines.firstOrNull() ?: "")
        var startDay = 27
        var startMonth = 4

        if (dateRangeMatch != null) {
            startDay = dateRangeMatch.groupValues[1].toInt()
            startMonth = dateRangeMatch.groupValues[2].toInt()
        }

        val dayOfWeekMap = mapOf(
            "Пн" to Calendar.MONDAY,
            "Вт" to Calendar.TUESDAY,
            "Ср" to Calendar.WEDNESDAY,
            "Чт" to Calendar.THURSDAY,
            "Пт" to Calendar.FRIDAY,
            "Сб" to Calendar.SATURDAY,
            "Вс" to Calendar.SUNDAY
        )

        val dayNumbers = mapOf(
            "Пн" to 1, "Вт" to 2, "Ср" to 3, "Чт" to 4, "Пт" to 5, "Сб" to 6, "Вс" to 7
        )

        var currentDayOfWeek = ""
        var currentDate = ""
        var isDayOff = false

        var i = 0
        while (i < lines.size) {
            var line = lines[i].trim()
            if (line.isEmpty()) {
                i++
                continue
            }

            val dayMatch = Regex("""^(Пн|Вт|Ср|Чт|Пт|Сб|Вс)""").find(line)
            if (dayMatch != null) {
                currentDayOfWeek = dayMatch.value
                isDayOff = line.contains("Выходной", ignoreCase = true)
                currentDate = calculateDate(startDay, startMonth, currentDayOfWeek, dayOfWeekMap)

                if (isDayOff) {
                    items.add(ScheduleItem("$currentDate $currentDayOfWeek", "Выходной", "", false))
                }

                // Проверяем, есть ли занятие в той же строке
                val timeMatch = Regex("""$currentDayOfWeek\s+(\d{1,2}\.\d{2})-(\d{1,2}\.\d{2})\s+(.+)""").find(line)
                if (timeMatch != null && !isDayOff) {
                    val startTime = timeMatch.groupValues[1].replace(".", ":")
                    val endTime = timeMatch.groupValues[2].replace(".", ":")
                    val timeRange = "$startTime - $endTime"
                    val startHour = startTime.split(":")[0].toInt()
                    val lessonNames = timeMatch.groupValues[3]
                    addLessonItemsSeparately(items, currentDate, currentDayOfWeek, timeRange, lessonNames, startHour, dayNumbers[currentDayOfWeek] ?: 0)
                }
                i++
                continue
            }

            // Обработка строк с занятиями
            val timeLessonMatch = Regex("""^(\d{1,2}\.\d{2})-(\d{1,2}\.\d{2})\s+(.+)""").find(line)
            if (timeLessonMatch != null && currentDayOfWeek.isNotEmpty() && !isDayOff) {
                val startTime = timeLessonMatch.groupValues[1].replace(".", ":")
                val endTime = timeLessonMatch.groupValues[2].replace(".", ":")
                val timeRange = "$startTime - $endTime"
                val startHour = startTime.split(":")[0].toInt()
                val lessonNames = timeLessonMatch.groupValues[3]
                addLessonItemsSeparately(items, currentDate, currentDayOfWeek, timeRange, lessonNames, startHour, dayNumbers[currentDayOfWeek] ?: 0)
            }

            i++
        }

        return items
    }

    // НОВАЯ ФУНКЦИЯ: Добавляет каждое занятие отдельно с индивидуальным isSelected
    private fun addLessonItemsSeparately(
        items: MutableList<ScheduleItem>,
        currentDate: String,
        currentDayOfWeek: String,
        timeRange: String,
        lessonNames: String,
        startHour: Int,
        dayNumber: Int
    ) {
        if (lessonNames.contains(",")) {
            // Разделяем занятия по запятым
            val lessons = lessonNames.split(",").map { it.trim() }
            for (lesson in lessons) {
                val normalizedLesson = normalizeLessonName(lesson)
                if (normalizedLesson.isNotEmpty()) {
                    // ДЛЯ КАЖДОГО ЗАНЯТИЯ ВЫЧИСЛЯЕМ isSelected ИНДИВИДУАЛЬНО
                    val isSelected = shouldBeSelectedByDefault(currentDayOfWeek, startHour, lesson, dayNumber)
                    items.add(ScheduleItem("$currentDate $currentDayOfWeek", timeRange, normalizedLesson, isSelected))
                }
            }
        } else {
            val normalizedLesson = normalizeLessonName(lessonNames)
            if (normalizedLesson.isNotEmpty()) {
                val isSelected = shouldBeSelectedByDefault(currentDayOfWeek, startHour, lessonNames, dayNumber)
                items.add(ScheduleItem("$currentDate $currentDayOfWeek", timeRange, normalizedLesson, isSelected))
            }
        }
    }

    private fun normalizeLessonName(lessonName: String): String {
        var name = lessonName.trim().lowercase()

        if (name.isEmpty() || name == "нет занятий") {
            return ""
        }

        // Специальные случаи для "растяжка"
        when (name) {
            "раст", "растяжка" -> return "растяжка"
            "раст ст", "ст раст", "растяжка ст", "ст растяжка" -> return "растяжка ст"
            "раст мл", "мл раст", "растяжка мл", "мл растяжка" -> return "растяжка мл"
        }

        // Определяем наличие маркеров (как отдельные слова или в конце/начале)
        val hasSt = Regex("""(^|\s)ст(\s|$)""").containsMatchIn(name) || name.endsWith(" ст") || name.startsWith("ст ")
        val hasMl = Regex("""(^|\s)мл(\s|$)""").containsMatchIn(name) || name.endsWith(" мл") || name.startsWith("мл ")

        // Удаляем маркеры "ст" и "мл" как отдельные слова
        var baseName = name
            .replace(Regex("""\bст\b"""), "")
            .replace(Regex("""\bмл\b"""), "")
            .trim()
            .replace(Regex("\\s+"), " ")

        // Приводим основу к стандартному виду
        val standardBase = when (baseName) {
            "раст", "растяжка" -> "растяжка"
            "лёд", "лед" -> "лёд"
            "офп" -> "офп"
            "сфп" -> "сфп"
            "хор" -> "хор"
            else -> baseName
        }

        // Формируем финальное название
        return when {
            hasSt && hasMl -> "$standardBase ст мл"
            hasSt -> "$standardBase ст"
            hasMl -> "$standardBase мл"
            else -> standardBase
        }
    }

    private fun shouldBeSelectedByDefault(dayOfWeek: String, startHour: Int, lessonName: String, dayNumber: Int): Boolean {
        // Будние дни до 12 - не выделяем
        if (dayNumber in 1..5 && startHour < 12) {
            return false
        }

        // Если есть "мл" - не выделяем
        if (lessonName.contains("мл", ignoreCase = true)) {
            return false
        }

        // Остальные выделяем
        return true
    }

    private fun calculateDate(startDay: Int, startMonth: Int, dayOfWeek: String, dayOfWeekMap: Map<String, Int>): String {
        val calendar = Calendar.getInstance()
        val currentYear = calendar.get(Calendar.YEAR)
        calendar.set(currentYear, startMonth - 1, startDay)

        val startDayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
        val targetDayOfWeek = dayOfWeekMap[dayOfWeek] ?: Calendar.MONDAY

        var diff = targetDayOfWeek - startDayOfWeek
        if (diff < 0) diff += 7

        calendar.add(Calendar.DAY_OF_YEAR, diff)
        return SimpleDateFormat("dd.MM", Locale.getDefault()).format(calendar.time)
    }
}
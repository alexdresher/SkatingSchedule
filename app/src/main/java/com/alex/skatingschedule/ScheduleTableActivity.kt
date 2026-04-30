package com.alex.skatingschedule

import android.Manifest
import android.accounts.Account
import android.content.Intent
import android.content.pm.PackageManager
import android.credentials.Credential
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport
import com.google.api.client.http.HttpRequestInitializer
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.util.store.FileDataStoreFactory
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.CalendarScopes
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.EventDateTime
import kotlinx.coroutines.*
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*

class ScheduleTableActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: ScheduleAdapter
    private var items: List<ScheduleItem> = emptyList()

    private val PERMISSIONS_REQUEST_CODE = 100
    private val TARGET_ACCOUNT_NAME = "advnoob@gmail.com"
    private val TARGET_ACCOUNT_TYPE = "com.google"

    private val standardLessons = listOf(
        "", "лёд", "лёд ст", "лёд мл", "офп", "офп ст", "офп мл",
        "сфп", "сфп ст", "сфп мл", "хор", "хор ст", "хор мл",
        "растяжка", "растяжка ст", "растяжка мл"
    )

    private val requiredPermissions = arrayOf(
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_schedule_table)

        recyclerView = findViewById(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        @Suppress("UNCHECKED_CAST")
        items = intent.getSerializableExtra("schedule_items") as? ArrayList<ScheduleItem> ?: emptyList()

        adapter = ScheduleAdapter(items)
        recyclerView.adapter = adapter

        val addToCalendarButton = findViewById<Button>(R.id.addToCalendarButton)
        addToCalendarButton.setOnClickListener {
            val selectedItems = items.filter { it.isSelected && it.selectedLesson.isNotEmpty() }
            if (selectedItems.isEmpty()) {
                Toast.makeText(this, "Выберите хотя бы одно занятие", Toast.LENGTH_SHORT).show()
            } else {
                checkPermissionsAndAdd(selectedItems)
            }
        }
    }

    private fun checkPermissionsAndAdd(selectedItems: List<ScheduleItem>) {
        val missingPermissions = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missingPermissions.toTypedArray(), PERMISSIONS_REQUEST_CODE)
        } else {
            // Запускаем в фоне через корутину
            createEventsViaCalendarApi(selectedItems)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSIONS_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                Toast.makeText(this, "Разрешения получены", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Нужны разрешения для работы с календарём", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ==================== GOOGLE CALENDAR API ====================

    private fun getCredential(): GoogleAccountCredential {
        val credential = GoogleAccountCredential.usingOAuth2(
            this,
            listOf(CalendarScopes.CALENDAR)
        )
        credential.selectedAccount = Account(TARGET_ACCOUNT_NAME, TARGET_ACCOUNT_TYPE)
        return credential
    }

    private fun getCalendarService(): Calendar {
        val credential = getCredential()

        // Создаём транспорт с таймаутами через HttpRequestInitializer
        //val transport = NetHttpTransport.Builder().build()
        val  HTTP_TRANSPORT:NetHttpTransport = GoogleNetHttpTransport.newTrustedTransport();

        val  service:Calendar =
        Calendar.Builder(HTTP_TRANSPORT, JSON_FACTORY, getCredentials(HTTP_TRANSPORT))
            .setApplicationName(APPLICATION_NAME)
            .build();

        // Настраиваем таймауты через HttpRequestInitializer
        val requestInitializer = HttpRequestInitializer { request ->
            credential.initialize(request)
            request.connectTimeout = 30 * 1000  // 30 секунд
            request.readTimeout = 30 * 1000     // 30 секунд
            request.writeTimeout = 30 * 1000    // 30 секунд
        }

        return Calendar.Builder(
            transport,
            GsonFactory.getDefaultInstance(),
            requestInitializer
        )
            .setApplicationName("Skatingschedule")
            .build()
    }

    @Throws(IOException::class)
    private fun getCredentials(HTTP_TRANSPORT: NetHttpTransport): Credential {
        // Load client secrets.
        val inputStream = javaClass.getResourceAsStream(CREDENTIALS_FILE_PATH)
            ?: throw FileNotFoundException("Resource not found: $CREDENTIALS_FILE_PATH")

        val clientSecrets = GoogleClientSecrets.load(JSON_FACTORY, InputStreamReader(inputStream))

        // Build flow and trigger user authorization request.
        val flow = GoogleAuthorizationCodeFlow.Builder(
            HTTP_TRANSPORT, JSON_FACTORY, clientSecrets, SCOPES
        )
            .setDataStoreFactory(FileDataStoreFactory(File(TOKENS_DIRECTORY_PATH)))
            .setAccessType("offline")
            .build()

        val receiver = LocalServerReceiver.Builder().setPort(8888).build()
        return AuthorizationCodeInstalledApp(flow, receiver).authorize("user")
    }


    private fun createEventsViaCalendarApi(selectedItems: List<ScheduleItem>) {
        // Запускаем корутину в фоновом потоке
        CoroutineScope(Dispatchers.IO).launch {
            var successCount = 0
            var failCount = 0

            try {
                val service = getCalendarService()
                val calendarId = "advnoob@gmail.com"

                // Обрабатываем КАЖДОЕ событие отдельно, не прерывая цикл
                for (item in selectedItems) {
                    try {
                        val dateStr = item.dayAndNumber.split(" ")[0]
                        val (startTime, endTime) = parseTimeRange(item.timeRange)

                        val startDateTimeStr = formatDateTimeForApi(dateStr, startTime)
                        val endDateTimeStr = formatDateTimeForApi(dateStr, endTime)

                        if (startDateTimeStr.isEmpty() || endDateTimeStr.isEmpty()) {
                            android.util.Log.e("CalendarDebug", "❌ Ошибка парсинга: ${item.dayAndNumber} ${item.timeRange}")
                            failCount++
                            continue  // ПРОДОЛЖАЕМ со следующим событием
                        }

                        val event = Event()
                            .setSummary(item.selectedLesson)
                            .setDescription("${item.dayAndNumber} ${item.timeRange}")

                        val startDateTime = com.google.api.client.util.DateTime(startDateTimeStr)
                        val start = EventDateTime().setDateTime(startDateTime).setTimeZone("Europe/Moscow")
                        event.start = start

                        val endDateTime = com.google.api.client.util.DateTime(endDateTimeStr)
                        val end = EventDateTime().setDateTime(endDateTime).setTimeZone("Europe/Moscow")
                        event.end = end

                        // Добавляем событие
                        val createdEvent = service.events().insert(calendarId, event).execute()

                        if (createdEvent != null && createdEvent.id != null) {
                            successCount++
                            android.util.Log.d("CalendarDebug", "✅ Добавлено (${successCount}/${selectedItems.size}): ${item.selectedLesson}")
                        } else {
                            failCount++
                            android.util.Log.e("CalendarDebug", "❌ Не удалось добавить: ${item.selectedLesson}")
                        }

                    } catch (e: Exception) {
                        failCount++
                        android.util.Log.e("CalendarDebug", "❌ Исключение для ${item.selectedLesson}: ${e.message}")
                        // НЕ прерываем цикл!
                    }
                }

                // Показываем результат
                withContext(Dispatchers.Main) {
                    val message = when {
                        failCount == 0 -> "$successCount из ${selectedItems.size} занятий добавлено в Google календарь"
                        successCount == 0 -> "Ошибка при добавлении (добавлено 0 из ${selectedItems.size})"
                        else -> "$successCount добавлено, $failCount с ошибкой (всего ${selectedItems.size})"
                    }
                    Toast.makeText(this@ScheduleTableActivity, message, Toast.LENGTH_LONG).show()
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    android.util.Log.e("CalendarDebug", "❌ Критическая ошибка: ${e.message}")
                    Toast.makeText(this@ScheduleTableActivity, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    // Константа для кода запроса
    companion object {
        private const val REQUEST_GOOGLE_CALENDAR_AUTH = 1001
    }
    // Обработка результата от экрана согласия
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_GOOGLE_CALENDAR_AUTH) {
            if (resultCode == RESULT_OK) {
                // Пользователь дал разрешение! Можно повторить попытку добавления событий.
                Toast.makeText(this, "Разрешение получено. Повторите попытку.", Toast.LENGTH_SHORT).show()
                // Здесь можно вызвать вашу функцию для повторного добавления
                // createEventsViaCalendarApi(pendingItems)
            } else {
                Toast.makeText(this, "Разрешение не получено. Невозможно добавить события.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun formatDateTimeForApi(dateStr: String, timeStr: String): String {
        val parts = dateStr.split(".")
        val day = parts[0].padStart(2, '0')
        val month = parts[1].padStart(2, '0')

        val currentYear = java.time.Year.now().value

        return "$currentYear-$month-${day}T$timeStr:00+03:00"
    }

    private fun parseTimeRange(timeRange: String): Pair<String, String> {
        val parts = timeRange.split(" - ")
        return Pair(parts[0], parts[1])
    }

    // ==================== АДАПТЕР ====================

    inner class ScheduleAdapter(private val items: List<ScheduleItem>) :
        RecyclerView.Adapter<ScheduleAdapter.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = layoutInflater.inflate(R.layout.item_schedule_row, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position], position)
        }

        override fun getItemCount() = items.size

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val daySeparator: View = itemView.findViewById(R.id.daySeparator)
            private val dayText: TextView = itemView.findViewById(R.id.dayText)
            private val timeText: TextView = itemView.findViewById(R.id.timeText)
            private val lessonSpinner: Spinner = itemView.findViewById(R.id.lessonSpinner)
            private val importCheckbox: CheckBox = itemView.findViewById(R.id.importCheckbox)

            fun bind(item: ScheduleItem, position: Int) {
                if (position > 0) {
                    val prevDay = items[position - 1].dayAndNumber.split(" ").firstOrNull()
                    val currentDay = item.dayAndNumber.split(" ").firstOrNull()
                    daySeparator.visibility = if (prevDay != currentDay) View.VISIBLE else View.GONE
                } else {
                    daySeparator.visibility = View.GONE
                }

                dayText.text = item.dayAndNumber
                timeText.text = item.timeRange

                val adapterSpinner = ArrayAdapter(
                    itemView.context,
                    android.R.layout.simple_spinner_item,
                    standardLessons
                )
                adapterSpinner.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                lessonSpinner.adapter = adapterSpinner

                val selectedIndex = standardLessons.indexOf(item.selectedLesson)
                if (selectedIndex >= 0) {
                    lessonSpinner.setSelection(selectedIndex)
                }

                lessonSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>, view: View?, pos: Int, id: Long) {
                        item.selectedLesson = standardLessons[pos]
                    }
                    override fun onNothingSelected(parent: AdapterView<*>) {}
                }

                importCheckbox.setOnCheckedChangeListener(null)
                importCheckbox.isChecked = item.isSelected
                importCheckbox.setOnCheckedChangeListener { _, isChecked ->
                    item.isSelected = isChecked
                }

                if (item.timeRange == "Выходной") {
                    importCheckbox.isEnabled = false
                    lessonSpinner.isEnabled = false
                } else {
                    importCheckbox.isEnabled = true
                    lessonSpinner.isEnabled = true
                }
            }
        }
    }
}
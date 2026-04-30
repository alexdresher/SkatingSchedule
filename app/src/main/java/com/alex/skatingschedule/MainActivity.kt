package com.alex.skatingschedule

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val inputText = findViewById<EditText>(R.id.inputText)
        val processButton = findViewById<Button>(R.id.processButton)

        processButton.setOnClickListener {
            val text = inputText.text.toString().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "Вставьте текст расписания", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val parser = ScheduleParser()
            val scheduleItems = parser.parse(text)

            if (scheduleItems.isEmpty()) {
                Toast.makeText(this, "Не удалось распознать расписание", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Используем putExtra для Serializable
            val intent = Intent(this, ScheduleTableActivity::class.java)
            intent.putExtra("schedule_items", ArrayList(scheduleItems))
            startActivity(intent)
            //startActivity(Intent(this, TestCheckboxActivity::class.java))
        }
    }
}
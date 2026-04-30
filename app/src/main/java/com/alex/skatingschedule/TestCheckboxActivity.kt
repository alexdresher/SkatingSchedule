package com.alex.skatingschedule

import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity

class TestCheckboxActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scrollView = ScrollView(this)
        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(16, 16, 16, 16)

        val checkboxes = mutableListOf<CheckBox>()

        for (i in 1..10) {
            val checkbox = CheckBox(this)
            checkbox.text = "Тестовый чекбокс $i"
            checkbox.id = i
            checkbox.setOnCheckedChangeListener { _, isChecked ->
                android.util.Log.d("Test", "Чекбокс $i: $isChecked")
            }
            layout.addView(checkbox)
            checkboxes.add(checkbox)
        }

        val button = Button(this)
        button.text = "Показать состояние"
        button.setOnClickListener {
            val states = checkboxes.joinToString("\n") { "Чекбокс ${it.id}: ${it.isChecked}" }
            android.widget.Toast.makeText(this, states, android.widget.Toast.LENGTH_LONG).show()
        }

        layout.addView(button)
        scrollView.addView(layout)
        setContentView(scrollView)
    }
}
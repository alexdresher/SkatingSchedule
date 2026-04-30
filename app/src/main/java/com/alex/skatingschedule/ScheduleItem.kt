package com.alex.skatingschedule

import java.io.Serializable

data class ScheduleItem(
    val dayAndNumber: String,
    val timeRange: String,
    var selectedLesson: String,
    var isSelected: Boolean
) : Serializable
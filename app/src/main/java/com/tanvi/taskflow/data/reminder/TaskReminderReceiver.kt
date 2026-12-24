
package com.tanvi.taskflow.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class TaskReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        val taskId = intent.getStringExtra("TASK_ID") ?: return
        val taskTitle = intent.getStringExtra("TASK_TITLE") ?: "Task Reminder"
        val taskDescription =
            intent.getStringExtra("TASK_DESCRIPTION") ?: ""

        val notificationHelper = NotificationHelper(context)

        notificationHelper.showTaskReminder(
            taskId = taskId,
            title = taskTitle,
            description = taskDescription
        )
    }
}

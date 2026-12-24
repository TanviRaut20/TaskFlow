
package com.tanvi.taskflow.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.tanvi.taskflow.data.local.TaskDatabaseProvider
import com.tanvi.taskflow.data.repository.toTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TaskReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {

            try {
                val appContext = context.applicationContext

                val database = TaskDatabaseProvider.getDatabase(
                    appContext
                )

                val tasks = database.taskDao()
                    .getTasksWithReminders()

                val scheduler = TaskReminderScheduler(appContext)

                tasks.forEach { taskEntity ->

                    val task = taskEntity.toTask()

                    scheduler.scheduleReminder(task)
                }


            } catch (exception: Exception) {

                Log.e(
                    "TaskReminderBoot",
                    "Failed to restore reminders",
                    exception
                )

            } finally {
                pendingResult.finish()
            }
        }
    }
}


package com.tanvi.taskflow.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.tanvi.taskflow.data.repository.TaskRepository
import com.tanvi.taskflow.data.reminder.TaskReminderScheduler

class TasksViewModelFactory(
    private val repository: TaskRepository,
    private val reminderScheduler: TaskReminderScheduler
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {

        if (modelClass.isAssignableFrom(TasksViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return TasksViewModel(
                repository,
                reminderScheduler
            ) as T
        }

        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

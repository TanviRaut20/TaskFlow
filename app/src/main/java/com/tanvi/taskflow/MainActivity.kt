package com.tanvi.taskflow

import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tanvi.taskflow.data.local.TaskDatabaseProvider
import com.tanvi.taskflow.data.model.Priority
import com.tanvi.taskflow.data.model.Task
import com.tanvi.taskflow.data.repository.TaskRepository
import com.tanvi.taskflow.ui.tasks.TasksAdapter
import com.tanvi.taskflow.databinding.ActivityMainBinding
import com.tanvi.taskflow.databinding.BottomSheetAddTaskBinding
import com.tanvi.taskflow.ui.tasks.TasksViewModel
import com.tanvi.taskflow.ui.tasks.TasksViewModelFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.tanvi.taskflow.ui.tasks.TaskFilter
import com.tanvi.taskflow.ui.tasks.TaskSortOption
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.Path
import android.graphics.RectF
import com.tanvi.taskflow.data.reminder.TaskReminderScheduler
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var tasksAdapter: TasksAdapter
    private lateinit var viewModel: TasksViewModel

    private var reminderCalendar = Calendar.getInstance()
    private var isReminderEnabled = false
    private var isReminderDateSelected = false
    private var isReminderTimeSelected = false


    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->

            if (isGranted) {
                // Notification permission granted
            } else {
                // User denied notification permission
            }
        }

    private val exactAlarmPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val alarmManager =
                    getSystemService(ALARM_SERVICE) as android.app.AlarmManager

                if (alarmManager.canScheduleExactAlarms()) {
                    // Exact alarm access granted
                }
            }
        }

    private fun requestNotificationPermission() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

            val permission = Manifest.permission.POST_NOTIFICATIONS

            if (ContextCompat.checkSelfPermission(
                    this,
                    permission
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(permission)
            }
        }
    }

    private fun requestExactAlarmPermission() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {

            val alarmManager =
                getSystemService(ALARM_SERVICE) as android.app.AlarmManager

            if (!alarmManager.canScheduleExactAlarms()) {

                val intent = Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:$packageName")
                )

                exactAlarmPermissionLauncher.launch(intent)
            }
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val database = TaskDatabaseProvider.getDatabase(applicationContext)
        val repository = TaskRepository(database.taskDao())

        val reminderScheduler = TaskReminderScheduler(applicationContext)

        val factory = TasksViewModelFactory(
            repository,
            reminderScheduler
        )

        viewModel = ViewModelProvider(this,factory)[TasksViewModel::class.java]


        tasksAdapter = TasksAdapter(onTaskChecked = { task, isChecked ->
                val updatedTask = task.copy(isCompleted = isChecked)
                viewModel.updateTask(updatedTask)
            }
        )

        setUpRecyclerView()
        observeTasks()
        setupTaskFilters()
        setUpSearch()
        setUpTaskSwipeActions()

        binding.fabAddTask.setOnClickListener {
            showAddTaskBottomSheet()
        }

        binding.btnSortTasks.setOnClickListener {
            showSortDialog()
        }
    }

    private fun showSortDialog(){
        val sortingOptions = arrayOf(
            "Newest first",
            "Priority (High → Low)",
            "Alphabetical (A–Z)")

        val selectedPosition = when (viewModel.selectedSortOption.value) {
            TaskSortOption.NEWEST_FIRST -> 0
            TaskSortOption.PRIORITY -> 1
            TaskSortOption.ALPHABETICAL -> 2
        }

        MaterialAlertDialogBuilder(this).setTitle("Sort tasks")
            .setSingleChoiceItems(sortingOptions, selectedPosition){ dialog, which ->
                val selectedSortOption = when (which) {
                    0 -> TaskSortOption.NEWEST_FIRST
                    1 -> TaskSortOption.PRIORITY
                    2 -> TaskSortOption.ALPHABETICAL
                    else -> TaskSortOption.NEWEST_FIRST
                }
                viewModel.sortTasks(selectedSortOption)
                dialog.dismiss()
        }.setNegativeButton("Cancel", null)
            .show()

    }

    private fun setupTaskFilters(){
        binding.chipGroupFilters.setOnCheckedStateChangeListener { group, checkIds ->
            val selectedFilter = when (checkIds.firstOrNull()){
                R.id.chipAll -> TaskFilter.ALL
                R.id.chipPending -> TaskFilter.PENDING
                R.id.chipCompleted -> TaskFilter.COMPLETED

                else -> TaskFilter.ALL
            }
            viewModel.setFilter(selectedFilter)
        }
    }

    private fun setUpRecyclerView() {
        binding.rvTasks.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = tasksAdapter
        }
    }

    private fun setUpSearch(){
        binding.etSearchTasks.doAfterTextChanged { editable ->
            viewModel.updateSearchQuery(editable.toString())
        }
    }


    private fun showAddTaskBottomSheet(task: Task? = null) {

        val dialog = BottomSheetDialog(this)
        val sheetBinding = BottomSheetAddTaskBinding.inflate(layoutInflater)

        dialog.setContentView(sheetBinding.root)

        selectPriority(sheetBinding)

        // Initialize reminder state
        reminderCalendar = Calendar.getInstance()

        isReminderEnabled = task?.hasReminder ?: false
        isReminderDateSelected = false
        isReminderTimeSelected = false

        task?.reminderTime?.let { reminderTime ->
            reminderCalendar.timeInMillis = reminderTime
            isReminderDateSelected = true
            isReminderTimeSelected = true
        }

        // Populate existing task details
        task?.let {
            sheetBinding.etTaskTitle.setText(it.title)
            sheetBinding.etTaskDescription.setText(it.description)
            sheetBinding.actTaskPriority.setText(it.priority.name, false)
        }

        sheetBinding.tvAddTaskTitle.text =
            if (task == null) "Create New Task" else "Edit Task"

        sheetBinding.btnSaveTask.text =
            if (task == null) "Add Task" else "Save Changes"

        // Initialize reminder switch
        sheetBinding.switchTaskReminder.isChecked = isReminderEnabled

        sheetBinding.layoutReminderOptions.visibility =
            if (isReminderEnabled) View.VISIBLE else View.GONE

        fun updateReminderLabels() {

            val dateFormat = SimpleDateFormat(
                "dd MMM yyyy",
                Locale.getDefault()
            )

            val timeFormat = SimpleDateFormat(
                "hh:mm a",
                Locale.getDefault()
            )

            sheetBinding.tvReminderDate.text =
                if (isReminderDateSelected) {
                    dateFormat.format(reminderCalendar.time)
                } else {
                    "No date selected"
                }

            sheetBinding.tvReminderTime.text =
                if (isReminderTimeSelected) {
                    timeFormat.format(reminderCalendar.time)
                } else {
                    "No time selected"
                }
        }

        updateReminderLabels()

        // Reminder switch listener
        sheetBinding.switchTaskReminder.setOnCheckedChangeListener {
                _, isChecked ->

            isReminderEnabled = isChecked

            sheetBinding.layoutReminderOptions.visibility =
                if (isChecked) View.VISIBLE else View.GONE

            if (isChecked) {
                requestNotificationPermission()
                requestExactAlarmPermission()
            }
        }
        // Date picker
        sheetBinding.btnSelectReminderDate.setOnClickListener {

            val year = reminderCalendar.get(Calendar.YEAR)
            val month = reminderCalendar.get(Calendar.MONTH)
            val day = reminderCalendar.get(Calendar.DAY_OF_MONTH)

            DatePickerDialog(
                this,
                { _, selectedYear, selectedMonth, selectedDay ->

                    reminderCalendar.set(
                        Calendar.YEAR,
                        selectedYear
                    )

                    reminderCalendar.set(
                        Calendar.MONTH,
                        selectedMonth
                    )

                    reminderCalendar.set(
                        Calendar.DAY_OF_MONTH,
                        selectedDay
                    )

                    isReminderDateSelected = true

                    updateReminderLabels()

                },
                year,
                month,
                day
            ).show()
        }

        // Time picker
        sheetBinding.btnSelectReminderTime.setOnClickListener {

            val hour = reminderCalendar.get(Calendar.HOUR_OF_DAY)
            val minute = reminderCalendar.get(Calendar.MINUTE)

            TimePickerDialog(
                this,
                { _, selectedHour, selectedMinute ->

                    reminderCalendar.set(
                        Calendar.HOUR_OF_DAY,
                        selectedHour
                    )

                    reminderCalendar.set(
                        Calendar.MINUTE,
                        selectedMinute
                    )

                    reminderCalendar.set(
                        Calendar.SECOND,
                        0
                    )

                    reminderCalendar.set(
                        Calendar.MILLISECOND,
                        0
                    )

                    isReminderTimeSelected = true

                    updateReminderLabels()

                },
                hour,
                minute,
                false
            ).show()
        }

        dialog.show()

        // Save task
        sheetBinding.btnSaveTask.setOnClickListener {

            val title = sheetBinding.etTaskTitle.text
                .toString().trim()

            if (title.isEmpty()) {
                sheetBinding.tilTaskTitle.error =
                    "Task title is required"
                return@setOnClickListener
            }

            sheetBinding.tilTaskTitle.error = null

            val description = sheetBinding.etTaskDescription.text
                .toString().trim()

            val selectedPriority =
                sheetBinding.actTaskPriority.text.toString()

            if (selectedPriority.isEmpty()) {
                sheetBinding.tilTaskPriority.error =
                    "Priority is required"
                return@setOnClickListener
            }

            sheetBinding.tilTaskPriority.error = null

            // Validate reminder
            if (isReminderEnabled) {

                if (!isReminderDateSelected || !isReminderTimeSelected) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Reminder Required")
                        .setMessage("Please select both date and time.")
                        .setPositiveButton("OK", null)
                        .show()

                    return@setOnClickListener
                }

                if (reminderCalendar.timeInMillis <= System.currentTimeMillis()) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Invalid Reminder")
                        .setMessage("Please select a future date and time.")
                        .setPositiveButton("OK", null)
                        .show()

                    return@setOnClickListener
                }
            }

            val reminderTime = if (isReminderEnabled) {
                reminderCalendar.timeInMillis
            } else {
                null
            }

            if (task == null) {

                val taskCreated = Task(
                    id = java.util.UUID.randomUUID().toString(),
                    title = title,
                    description = description,
                    priority = Priority.valueOf(
                        selectedPriority.uppercase()
                    ),
                    hasReminder = isReminderEnabled,
                    reminderTime = reminderTime
                )

                viewModel.insertTask(taskCreated)

            } else {

                val updatedTask = task.copy(
                    title = title,
                    description = description,
                    priority = Priority.valueOf(
                        selectedPriority.uppercase()
                    ),
                    hasReminder = isReminderEnabled,
                    reminderTime = reminderTime
                )

                viewModel.updateTask(updatedTask)
            }

            dialog.dismiss()
        }
    }


    private fun updateEmptyState(isEmpty: Boolean) {
        binding.rvTasks.visibility =
            if (isEmpty) View.GONE else View.VISIBLE

        binding.layoutEmptyState.visibility =
            if (isEmpty) View.VISIBLE else View.GONE
    }

    private fun selectPriority(sheetBinding: BottomSheetAddTaskBinding) {
        val items = listOf("Low", "Medium", "High")
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, items)
        sheetBinding.actTaskPriority.setAdapter(adapter)
    }

    private fun observeTasks(){
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED){
                viewModel.filteredTasks.collect { tasks ->
                    tasksAdapter.submitList(tasks)
                    updateEmptyState(tasks.isEmpty())
                }
            }
        }
    }

    private fun setUpTaskSwipeActions(){
        val swipeCallBack = object : ItemTouchHelper.SimpleCallback(
            0,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ){
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                return false
            }

            override fun onSwiped(
                viewHolder: RecyclerView.ViewHolder,
                direction: Int
            ) {
                val position = viewHolder.bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION){
                    val task = tasksAdapter.currentList[position]

                    when(direction){
                        ItemTouchHelper.LEFT -> {
                            //Delete task
                            val deleteDialog = MaterialAlertDialogBuilder(this@MainActivity)
                                .setTitle("Delete Task?")
                                .setMessage("Are you sure you want to delete '${task.title}'?")
                                .setNegativeButton("Cancel"){ dialog, _ ->
                                    dialog.dismiss()
                                }
                                .setPositiveButton("Delete"){ _,_ ->
                                    viewModel.deleteTask(task)
                                }.show()

                            deleteDialog.setOnDismissListener {
                                tasksAdapter.notifyItemChanged(position)
                            }
                        }

                        ItemTouchHelper.RIGHT -> {
                            //Edit task
                            tasksAdapter.notifyItemChanged(position)
                            showAddTaskBottomSheet(task)
                        }
                    }
                }
            }

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {

                val itemView = viewHolder.itemView
                val paint = Paint()

                if (dX > 0){
                    // Swiping RIGHT: Edit background
                    paint.color = Color.parseColor("#6750A4")

                    c.drawRect(
                        itemView.left.toFloat(),
                        itemView.top.toFloat(),
                        itemView.left + dX,
                        itemView.bottom.toFloat(),
                        paint
                    )
                } else if (dX < 0){
                    // Swiping LEFT: Delete background
                    paint.color = Color.parseColor("#D93636")
                    c.drawRect(
                        itemView.right + dX,
                        itemView.top.toFloat(),
                        itemView.right.toFloat(),
                        itemView.bottom.toFloat(),
                        paint
                    )
                }
                val centerY = itemView.top + itemView.height / 2f
                val centerX = if (dX > 0) {
                    itemView.left + dX / 2f
                } else {
                    itemView.right + dX / 2f
                }

                val iconSize = (24 * resources.displayMetrics.density).toInt()
                val iconTop = (centerY - iconSize / 2).toInt()

                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 14f * resources.displayMetrics.scaledDensity
                    typeface = Typeface.DEFAULT_BOLD
                    textAlign = Paint.Align.LEFT
                }

                val actionText = if (dX > 0) "EDIT" else "DELETE"
                val textWidth = textPaint.measureText(actionText)
                val spacing = 8f * resources.displayMetrics.density

                val totalWidth = iconSize + spacing + textWidth
                val startX = centerX - totalWidth / 2f

                val iconLeft = startX.toInt()
                val iconRight = iconLeft + iconSize

                val textX = iconRight + spacing
                val textY = centerY + textPaint.textSize / 3f

                if (dX > 0) {
                    drawSwipeIcon(
                        c,
                        R.drawable.ic_edit,
                        iconLeft,
                        iconTop,
                        iconRight,
                        iconTop + iconSize
                    )
                } else if (dX < 0) {
                    drawSwipeIcon(
                        c,
                        R.drawable.ic_delete,
                        iconLeft,
                        iconTop,
                        iconRight,
                        iconTop + iconSize
                    )
                }

                if (dX > 0 || dX < 0) {
                    c.drawText(
                        actionText,
                        textX,
                        textY,
                        textPaint
                    )
                }


                super.onChildDraw(
                    c,
                    recyclerView,
                    viewHolder,
                    dX,
                    dY,
                    actionState,
                    isCurrentlyActive
                )
            }
        }

        val itemTouchHelper = ItemTouchHelper(swipeCallBack)
        itemTouchHelper.attachToRecyclerView(binding.rvTasks)
    }

    private fun drawSwipeIcon(
        canvas: Canvas,
        drawableRes: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ) {
        val drawable = getDrawable(drawableRes) ?: return
        drawable.setBounds(left, top, right, bottom)
        drawable.setTint(Color.WHITE)
        drawable.draw(canvas)
    }


}
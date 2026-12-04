package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.deskhub.app.domain.model.Task
import java.time.Instant

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val description: String?,
    val dueDate: Long?,
    val isCompleted: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toDomain(): Task = Task(
        id = id,
        title = title,
        description = description,
        dueDate = dueDate?.let(Instant::ofEpochMilli),
        isCompleted = isCompleted,
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt),
    )

    companion object {
        fun fromDomain(task: Task): TaskEntity = TaskEntity(
            id = task.id,
            title = task.title,
            description = task.description,
            dueDate = task.dueDate?.toEpochMilli(),
            isCompleted = task.isCompleted,
            createdAt = task.createdAt.toEpochMilli(),
            updatedAt = task.updatedAt.toEpochMilli(),
        )
    }
}

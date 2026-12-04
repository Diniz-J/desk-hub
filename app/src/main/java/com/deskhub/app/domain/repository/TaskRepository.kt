package com.deskhub.app.domain.repository

import com.deskhub.app.domain.model.Task
import kotlinx.coroutines.flow.Flow

interface TaskRepository {
    fun observeAll(): Flow<List<Task>>
    fun observePending(): Flow<List<Task>>
    suspend fun upsert(task: Task): Long
    suspend fun setCompleted(id: Long, completed: Boolean)
    suspend fun delete(id: Long)
}

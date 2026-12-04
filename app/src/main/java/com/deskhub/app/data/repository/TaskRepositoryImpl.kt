package com.deskhub.app.data.repository

import com.deskhub.app.data.local.dao.TaskDao
import com.deskhub.app.data.local.entity.TaskEntity
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.TaskRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

class TaskRepositoryImpl(private val dao: TaskDao) : TaskRepository {
    override fun observeAll(): Flow<List<Task>> =
        dao.observeAll().map { rows -> rows.map(TaskEntity::toDomain) }

    override fun observePending(): Flow<List<Task>> =
        dao.observePending().map { rows -> rows.map(TaskEntity::toDomain) }

    override suspend fun upsert(task: Task): Long =
        dao.upsert(TaskEntity.fromDomain(task))

    override suspend fun setCompleted(id: Long, completed: Boolean) =
        dao.setCompleted(id, completed, Instant.now().toEpochMilli())

    override suspend fun delete(id: Long) = dao.delete(id)
}

package com.unimate.app.data.repository

import com.unimate.app.data.local.SemesterDao
import com.unimate.app.domain.Semester
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SemesterRepository(private val semesterDao: SemesterDao) {
    fun observeSemesters(): Flow<List<Semester>> = semesterDao.observeSemesters().map { entities ->
        entities.map { Semester(id = it.id, name = it.name) }
    }
}

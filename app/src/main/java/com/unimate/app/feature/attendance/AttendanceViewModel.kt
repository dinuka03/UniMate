package com.unimate.app.feature.attendance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.unimate.app.data.repository.AttendanceRecord
import com.unimate.app.data.repository.AttendanceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface AttendanceState {
    data object Loading : AttendanceState
    data object Error : AttendanceState
    data class Ready(val records: List<AttendanceRecord>) : AttendanceState
}

class AttendanceViewModel(val repository: AttendanceRepository) : ViewModel() {
    val state = repository.records.map<List<AttendanceRecord>, AttendanceState> { AttendanceState.Ready(it) }
        .catch { if (it is CancellationException) throw it else emit(AttendanceState.Error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AttendanceState.Loading)
    val clock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(15_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), System.currentTimeMillis())
}

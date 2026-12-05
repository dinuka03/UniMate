package com.unimate.app.feature.home

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.unimate.app.data.repository.SemesterRepository
import com.unimate.app.domain.Semester
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Ready(val semesters: List<Semester>) : HomeUiState
    data object Unavailable : HomeUiState
}

class HomeViewModel(repository: SemesterRepository) : ViewModel() {
    val uiState = repository.observeSemesters()
        .map<List<Semester>, HomeUiState> { HomeUiState.Ready(it) }
        .catch { error ->
            if (error is SQLiteException) emit(HomeUiState.Unavailable) else throw error
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)
}

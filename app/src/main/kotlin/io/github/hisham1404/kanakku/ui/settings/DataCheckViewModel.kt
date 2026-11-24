package io.github.hisham1404.kanakku.ui.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.data.DataCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the Data check screen shows. */
sealed interface DataCheckUiState {
    /** The counts are being read; the database may still be opening. */
    data object Loading : DataCheckUiState

    /** The counts, as they are now. */
    data class Ready(val check: DataCheck) : DataCheckUiState

    /** The database could not be read. The screen says so in fixed words, never the error's text. */
    data object Failed : DataCheckUiState
}

/**
 * Data check's state holder (decision 11). [counts] are the database's counts as they change
 * (AppContainer.dataCheck); this only turns them into what the screen shows. The counts flow is
 * watched while the screen is on view, and for 5 seconds after, so turning the phone does not
 * read everything again.
 */
class DataCheckViewModel(counts: Flow<DataCheck>) : ViewModel() {
    /** Loading, then the counts as they change, or Failed if the database could not be read. */
    val state: StateFlow<DataCheckUiState> = counts
        // `map<A, B>` names both types, so the stream is of the wider DataCheckUiState and can also emit Failed.
        .map<DataCheck, DataCheckUiState> { DataCheckUiState.Ready(it) }
        .catch { error ->
            // The class name only, never the message.
            Log.w(TAG, "Data check could not read the database: ${error.javaClass.simpleName}")
            emit(DataCheckUiState.Failed)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = DataCheckUiState.Loading)

    private companion object {
        const val TAG = "DataCheckViewModel"
    }
}

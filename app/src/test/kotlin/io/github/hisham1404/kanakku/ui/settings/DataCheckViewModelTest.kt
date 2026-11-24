package io.github.hisham1404.kanakku.ui.settings

import io.github.hisham1404.kanakku.data.DataCheck
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.parser.ledger.PairType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

/**
 * The Data check screen's state. A ViewModel runs its work on Android's main thread, which a unit
 * test does not have, so the test lends it one with `Dispatchers.setMain`. The counts are made up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DataCheckViewModelTest {

    private val sample = DataCheck(
        messages = ParseStatus.entries.associateWith { 3 },
        failedSaves = 0,
        transactions = 12,
        duplicatesSetAside = 1,
        possibleDuplicates = 0,
        derivedCardSides = 2,
        pairs = PairType.entries.associateWith { DataCheck.Strengths(strong = 1, weak = 0) },
        lastScanAt = 1_795_000_000_000L,
    )

    @Before
    fun lendAMainThread() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun giveItBack() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the screen loads, then shows the counts, and follows them as they change`() = runTest {
        // A StateFlow keeps its latest value, so the counts arrive whenever the screen starts watching.
        val counts = MutableStateFlow<DataCheck?>(null)
        val viewModel = DataCheckViewModel(counts.filterNotNull())
        val seen = mutableListOf<DataCheckUiState>()
        backgroundScope.launch { viewModel.state.toList(seen) }
        runCurrent()
        assertEquals(listOf<DataCheckUiState>(DataCheckUiState.Loading), seen)

        counts.value = sample
        runCurrent()
        assertEquals(DataCheckUiState.Ready(sample), seen.last())

        val later = sample.copy(transactions = 13)
        counts.value = later
        runCurrent()
        assertEquals(DataCheckUiState.Ready(later), seen.last())
    }

    @Test
    fun `a database that cannot be read shows as failed`() = runTest {
        val opened = MutableStateFlow(false)
        val counts = opened.filter { it }.map<Boolean, DataCheck> { error("the database could not be opened") }
        val viewModel = DataCheckViewModel(counts)
        val seen = mutableListOf<DataCheckUiState>()
        backgroundScope.launch { viewModel.state.toList(seen) }
        runCurrent()

        opened.value = true
        runCurrent()

        assertEquals(listOf(DataCheckUiState.Loading, DataCheckUiState.Failed), seen)
    }
}

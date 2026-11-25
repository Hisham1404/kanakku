package io.github.hisham1404.kanakku.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.data.DataCheck
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.ledger.PairType
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.format.groupIndian
import io.github.hisham1404.kanakku.ui.format.shortDateTime
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.Instant

/** Data check as the navigation shows it. */
@Composable
fun DataCheckRoute(viewModel: DataCheckViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DataCheckScreen(state = state, onBack = onBack, modifier = modifier)
}

/**
 * Data check (decision 11): counts from the database, in Settings' sections and rows, for
 * checking the phone against the private ledger report. Numbers only: no message text, no amounts,
 * no names. Shows nothing while the counts load, as Settings does.
 */
@Composable
fun DataCheckScreen(state: DataCheckUiState, onBack: () -> Unit, modifier: Modifier = Modifier) {
    KanakkuScreen(
        modifier = modifier,
        topBar = { PushedTopBar(title = stringResource(R.string.data_check_title), onNavigate = onBack) },
    ) { padding ->
        when (state) {
            DataCheckUiState.Loading -> Unit
            DataCheckUiState.Failed -> Text(
                text = stringResource(R.string.data_check_failed),
                style = KanakkuType.body,
                color = KanakkuTheme.colors.ink2,
                modifier = Modifier
                    .padding(padding)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
            is DataCheckUiState.Ready -> DataCheckList(state.check, padding)
        }
    }
}

@Composable
private fun DataCheckList(check: DataCheck, padding: PaddingValues) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
    ) {
        item(key = "messages") {
            SettingsSection(stringResource(R.string.data_check_messages), first = true) {
                ParseStatus.entries.forEachIndexed { index, status ->
                    InfoRow(title = statusLabel(status), subtitle = count(check.messages[status] ?: 0), showDivider = index > 0)
                }
                InfoRow(title = stringResource(R.string.data_check_failed_saves), subtitle = count(check.failedSaves), showDivider = true)
            }
        }
        item(key = "ledger") {
            SettingsSection(stringResource(R.string.data_check_ledger)) {
                InfoRow(title = stringResource(R.string.data_check_transactions), subtitle = count(check.transactions))
                InfoRow(title = stringResource(R.string.data_check_duplicates), subtitle = count(check.duplicatesSetAside), showDivider = true)
                InfoRow(title = stringResource(R.string.data_check_possible_duplicates), subtitle = count(check.possibleDuplicates), showDivider = true)
                InfoRow(title = stringResource(R.string.data_check_derived), subtitle = count(check.derivedCardSides), showDivider = true)
            }
        }
        item(key = "pairs") {
            SettingsSection(stringResource(R.string.data_check_pairs)) {
                PairType.entries.forEachIndexed { index, type ->
                    val strengths = check.pairs[type] ?: DataCheck.Strengths(strong = 0, weak = 0)
                    InfoRow(
                        title = pairLabel(type),
                        subtitle = stringResource(R.string.data_check_pair_counts, count(strengths.strong), count(strengths.weak)),
                        showDivider = index > 0,
                    )
                }
            }
        }
        item(key = "inbox") {
            SettingsSection(stringResource(R.string.data_check_inbox)) {
                InfoRow(title = stringResource(R.string.data_check_last_scan), subtitle = lastScanLine(check.lastScanAt))
            }
        }
    }
}

/** A count with Indian digit grouping: "1,23,456". */
private fun count(value: Int): String = groupIndian(value.toString())

/** A parse status in words. The `when` covers every status, so a new one makes the build fail here. */
@Composable
private fun statusLabel(status: ParseStatus): String = stringResource(
    when (status) {
        ParseStatus.PENDING -> R.string.data_check_status_pending
        ParseStatus.TRANSACTION -> R.string.data_check_status_transaction
        ParseStatus.NOTICE -> R.string.data_check_status_notice
        ParseStatus.CARD_BILL -> R.string.data_check_status_card_bill
        ParseStatus.DECLINED -> R.string.data_check_status_declined
        ParseStatus.UNKNOWN -> R.string.data_check_status_unknown
        ParseStatus.PROMOTION -> R.string.data_check_status_promotion
        ParseStatus.NOT_MONEY -> R.string.data_check_status_not_money
    },
)

/** A pair type in words. The `when` covers every type, so a new one makes the build fail here. */
@Composable
private fun pairLabel(type: PairType): String = stringResource(
    when (type) {
        PairType.TRANSFER -> R.string.data_check_pair_transfer
        PairType.CARD_BILL -> R.string.data_check_pair_card_bill
        PairType.ATM_REVERSAL -> R.string.data_check_pair_atm_reversal
        PairType.REVERSAL -> R.string.data_check_pair_reversal
    },
)

/** When the last scan began, in India's time ("21 Nov, 8:42 pm"), or "Not yet". */
@Composable
private fun lastScanLine(epochMillis: Long?): String =
    if (epochMillis == null) {
        stringResource(R.string.data_check_never)
    } else {
        shortDateTime(Instant.ofEpochMilli(epochMillis).atZone(IST).toLocalDateTime())
    }

/** Data check with made-up counts. */
@KanakkuScreenPreviews
@Composable
private fun DataCheckScreenPreview() {
    KanakkuTheme {
        DataCheckScreen(
            state = DataCheckUiState.Ready(
                DataCheck(
                    messages = ParseStatus.entries.associateWith { if (it == ParseStatus.TRANSACTION) 1_240 else 12 },
                    failedSaves = 0,
                    transactions = 1_310,
                    duplicatesSetAside = 18,
                    possibleDuplicates = 2,
                    derivedCardSides = 6,
                    pairs = PairType.entries.associateWith { DataCheck.Strengths(strong = 9, weak = 1) },
                    lastScanAt = 1_795_000_000_000L,
                ),
            ),
            onBack = {},
        )
    }
}

package io.github.hisham1404.kanakku.ui.model

/**
 * What Settings shows (the Settings board). Each switch mirrors one stored setting in
 * [SettingsStore].
 *
 * @property selfNames the names your banks print for you, joined: "NIKHIL MENON, N MENON", or
 * empty before you add one (decision 16).
 * @property ownUpiIds your own UPI IDs, joined the same way, or empty.
 * @property unknownMessages how many bank messages no template could read.
 * @property scan the latest read of the inbox, for "Scan the inbox again".
 */
data class SettingsUiState(
    val hideAmounts: Boolean,
    val appLockOn: Boolean,
    val lockTimeout: LockTimeout,
    val amountsInNotifications: Boolean,
    val countCashWithdrawals: Boolean,
    val selfNames: String,
    val ownUpiIds: String,
    val unknownMessages: Int,
    val templates: List<TemplateVersion>,
    val scan: ScanState,
)

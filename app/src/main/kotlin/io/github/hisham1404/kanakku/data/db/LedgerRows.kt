package io.github.hisham1404.kanakku.data.db

import io.github.hisham1404.kanakku.parser.ledger.ByHand
import io.github.hisham1404.kanakku.parser.ledger.DuplicateMatch
import io.github.hisham1404.kanakku.parser.ledger.HandLink
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.RowLink
import java.time.Instant

// How a stored transaction becomes the parser's LedgerRow and back. Every field the ledger rules
// read is stored, so a row read back is the row the pipeline made (CLAUDE.md rule 3: the numbers
// stay the parser's). These are extension functions: `row.toEntity(...)` reads like a method of
// LedgerRow, though LedgerRow lives in the parser module and knows nothing of Room.

/**
 * The row as the ledger rules see it. A row you entered by hand has no SMS ([rawMessageId] is
 * null): the rules keep it as it is and never compare an SMS with it (decision 42).
 */
fun TransactionEntity.toLedgerEntry(): LedgerEntry = LedgerEntry(
    id = id,
    rawSmsId = rawMessageId,
    bank = bank,
    accountId = accountId,
    accountType = accountType,
    accountDigits = accountDigits,
    amountPaise = amountPaise,
    direction = direction,
    kind = kind,
    date = txnDate,
    receivedAt = Instant.ofEpochMilli(receivedAt),
    channel = channel,
    reference = reference,
    counterparty = counterparty,
    vpa = vpa,
    hints = hints,
    linkedId = linkedTxnId,
    derived = derived,
    excluded = excluded,
    balancePaise = balancePaise,
    availableLimitPaise = availableLimitPaise,
    instrument = instrument,
)

/** What you set by hand on the row (decision 4). */
fun TransactionEntity.byHand(): ByHand = ByHand(
    kind = handKind,
    link = when {
        handLinkedId != null -> HandLink.LinkedTo(handLinkedId)
        handUnlinked -> HandLink.Unlinked
        else -> null
    },
    categoryKey = handCategoryKey,
    counted = handCounted,
    note = note,
)

/**
 * The row as LedgerPipeline keeps it. Its category is left out: the pipeline works it out again
 * for every row it returns, from the row's kind and payee and from what you chose by hand.
 */
fun TransactionEntity.toLedgerRow(): LedgerRow = LedgerRow(
    entry = toLedgerEntry(),
    kindReason = kindReason,
    kindSure = kindSure,
    // The strength, not the type, says whether there is a link: a derived card side and a link
    // you made have no pair type.
    link = linkStrength?.let { RowLink(linkType, it, linkReason.orEmpty()) },
    duplicate = duplicateOf?.let { DuplicateMatch(it, duplicateReason.orEmpty(), sure = duplicateSure ?: true) },
    review = reviewReasons,
    byHand = byHand(),
    keptAside = keptAside,
    notAdded = notAdded,
)

/**
 * The row to store for [this] pipeline row: read from an SMS, or entered by hand when it has none.
 * [createdAt] and [updatedAt] are in epoch milliseconds; a row already stored keeps its own [createdAt].
 */
fun LedgerRow.toEntity(createdAt: Long, updatedAt: Long): TransactionEntity = TransactionEntity(
    id = entry.id,
    rawMessageId = entry.rawSmsId,
    source = if (entry.isManual) TxnSource.MANUAL else TxnSource.SMS,
    accountId = entry.accountId,
    accountType = entry.accountType,
    bank = entry.bank,
    instrument = entry.instrument,
    accountDigits = entry.accountDigits,
    amountPaise = entry.amountPaise,
    direction = entry.direction,
    kind = entry.kind,
    kindReason = kindReason,
    kindSure = kindSure,
    channel = entry.channel,
    counterparty = entry.counterparty,
    vpa = entry.vpa,
    reference = entry.reference,
    hints = entry.hints,
    balancePaise = entry.balancePaise,
    availableLimitPaise = entry.availableLimitPaise,
    txnDate = entry.date,
    receivedAt = entry.receivedAt.toEpochMilli(),
    linkType = link?.type,
    linkStrength = link?.strength,
    linkReason = link?.reason,
    duplicateOf = duplicate?.originalId,
    duplicateSure = duplicate?.sure,
    duplicateReason = duplicate?.reason,
    merchantKey = category?.merchant?.key,
    merchantName = category?.merchant?.displayName,
    categoryKey = category?.categoryKey,
    categoryLayer = category?.layer,
    categoryScore = category?.score,
    categoryReason = category?.reason,
    reviewReasons = review,
    needsReview = needsReview,
    linkedTxnId = entry.linkedId,
    derived = entry.derived,
    excluded = entry.excluded,
    keptAside = keptAside,
    notAdded = notAdded,
    handKind = byHand.kind,
    handLinkedId = (byHand.link as? HandLink.LinkedTo)?.id,
    handUnlinked = byHand.link == HandLink.Unlinked,
    handCategoryKey = byHand.categoryKey,
    handCounted = byHand.counted,
    note = byHand.note,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

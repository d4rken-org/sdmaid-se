package eu.darken.sdmse.common.upgrade.core.billing

import com.android.billingclient.api.Purchase
import eu.darken.sdmse.common.upgrade.core.billing.client.isPurchased
import eu.darken.sdmse.common.upgrade.core.billing.client.isRelevant

/**
 * Play's purchase state, split by what it may be used for. [purchases] is the entitlement carrier
 * and PURCHASED-only by construction, so no consumer can grant Pro (or stamp the grace cache) from
 * a payment Play is still processing; [pendingPurchases] keeps that payment visible to the UI.
 * [isComplete]: both product types answered, so a missing purchase is really missing. Without it
 * the data only proves what it contains. [isCurrent]: the purchases listed are a current answer,
 * not snapshots kept from an earlier lookup or a connection that is gone.
 */
data class BillingData(
    val purchases: Collection<Purchase>,
    val pendingPurchases: Collection<Purchase> = emptyList(),
    val isComplete: Boolean = true,
    val isCurrent: Boolean = true,
) {

    companion object {
        // The one place raw Play data becomes a BillingData: splitting here (instead of at each
        // consumer) is what keeps "pending never grants Pro" a property of the type. Anything
        // that is neither PURCHASED nor PENDING is dropped — it is not an entitlement and not a
        // payment in progress.
        fun from(raw: Collection<Purchase>, isComplete: Boolean, isCurrent: Boolean): BillingData {
            val relevant = raw.filter { it.isRelevant }
            val (purchased, pending) = relevant.partition { it.isPurchased }
            return BillingData(
                purchases = purchased,
                pendingPurchases = pending,
                isComplete = isComplete,
                isCurrent = isCurrent,
            )
        }

        // A lookup's answer from a connection's two views: owned purchases from `current` only,
        // payments in progress from `current` and `merged` (one of a failed type stays visible). One
        // entry per purchase token, the current answer winning, so a purchase is never listed as
        // both owned and pending.
        fun fromLookup(
            current: Collection<Purchase>,
            merged: Collection<Purchase>,
            isComplete: Boolean,
        ): BillingData {
            val owned = current.filter { it.isPurchased }
            val ownedTokens = owned.mapTo(mutableSetOf()) { it.purchaseToken }
            val pending = (current + merged)
                .filter { !it.isPurchased && it.purchaseToken !in ownedTokens }
                .distinctBy { it.purchaseToken }
            return from(owned + pending, isComplete = isComplete, isCurrent = true)
        }
    }
}

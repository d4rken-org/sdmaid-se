package eu.darken.sdmse.common.upgrade.core.billing

import com.android.billingclient.api.Purchase
import com.android.billingclient.api.Purchase.PurchaseState
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class BillingDataTest : BaseTest() {

    private fun purchase(token: String, state: Int) = mockk<Purchase>().apply {
        every { purchaseToken } returns token
        every { purchaseState } returns state
    }

    @Test fun `owned purchases come from the current view only`() {
        val current = purchase("current", PurchaseState.PURCHASED)
        val kept = purchase("kept", PurchaseState.PURCHASED)

        BillingData.fromLookup(listOf(current), listOf(current, kept), isComplete = false) shouldBe
            BillingData(listOf(current), isComplete = false)
    }

    @Test fun `a pending payment from either view is listed once, the current one winning`() {
        val currentPending = purchase("p", PurchaseState.PENDING)
        val mergedPending = purchase("p", PurchaseState.PENDING)
        val failedTypePending = purchase("q", PurchaseState.PENDING)

        BillingData.fromLookup(
            current = listOf(currentPending),
            merged = listOf(mergedPending, failedTypePending),
            isComplete = false,
        ) shouldBe BillingData(emptyList(), listOf(currentPending, failedTypePending), isComplete = false)
    }

    @Test fun `a purchase owned in the current view is not also pending`() {
        val owned = purchase("t", PurchaseState.PURCHASED)
        val pending = purchase("t", PurchaseState.PENDING)

        BillingData.fromLookup(listOf(owned), listOf(pending), isComplete = false) shouldBe
            BillingData(listOf(owned), isComplete = false)
    }

    @Test fun `a purchase in neither state is dropped`() {
        val unspecified = purchase("u", PurchaseState.UNSPECIFIED_STATE)

        BillingData.fromLookup(listOf(unspecified), listOf(unspecified), isComplete = true) shouldBe
            BillingData(emptyList())
    }
}

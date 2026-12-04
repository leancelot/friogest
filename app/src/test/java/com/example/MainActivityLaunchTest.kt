package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.MeatCategory
import com.example.data.model.MovementReason
import com.example.data.repository.InventoryRepository
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `main activity launches cleanly and enters offline mode when firebase unavailable`() {
        val context = composeRule.activity.applicationContext
        val firebaseApps = FirebaseApp.getApps(context)
        if (firebaseApps.isEmpty()) {
            composeRule.onNodeWithTag("offline_mode_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("offline_mode_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_dashboard").assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun `offline local repository persists batch entry and stock exit`() {
        runBlocking {
            val context = composeRule.activity.applicationContext
            val repo = InventoryRepository(db = null, appContext = context)
            val expiry = System.currentTimeMillis() + 5L * 86_400_000L

            val entryResult = repo.registerBatchEntry(
                userId = "offline_local",
                productId = null,
                productName = "Alcatra Bovina",
                internalCode = "AC-99",
                productBarcode = "7890000000991",
                boxTrackingCode = "CX-01",
                lotNumber = "LOTE-TEST",
                expiryDateMillis = expiry,
                arrivalTempCelsius = 2.5,
                weightKg = 20.0,
                boxCount = 2L,
                baleCount = 0L,
                receivedBy = "Carlos",
                receivedAtMillis = System.currentTimeMillis(),
                supplierName = "Frigorífico Teste",
                invoiceNumber = "1001",
                category = MeatCategory.BOVINO
            )
            assertTrue(entryResult.isSuccess)

            val batches = repo.observeBatchesWithMetadata("offline_local").first().batches
            val inserted = batches.first { it.lotNumber == "LOTE-TEST" }
            assertEquals(20.0, inserted.weightKg, 0.01)

            val exitResult = repo.registerStockExit(
                userId = "offline_local",
                batch = inserted,
                removeKg = 5.0,
                removeBoxes = 0L,
                removeBales = 0L,
                reason = MovementReason.VENDA,
                operatorName = "Carlos",
                notes = "Teste"
            )
            assertTrue(exitResult.isSuccess)

            val afterExit = repo.observeBatchesWithMetadata("offline_local").first().batches
                .first { it.id == inserted.id }
            assertEquals(15.0, afterExit.weightKg, 0.01)

            repo.deleteBatch("offline_local", inserted.id)
        }
    }
}

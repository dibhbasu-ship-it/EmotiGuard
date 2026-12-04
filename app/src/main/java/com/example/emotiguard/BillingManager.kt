package com.example.emotiguard

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * Wraps Google Play Billing for a single one-time "Pro unlock" (non-consumable).
 * Play is the source of truth: on connect we restore any existing purchase and
 * cache the result in AppSettings so gating works offline.
 */
class BillingManager(
    context: Context,
    private val settings: AppSettings,
    private val onProChanged: (Boolean) -> Unit,
    private val log: (String) -> Unit
) : PurchasesUpdatedListener {

    private var productDetails: ProductDetails? = null

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    val priceText: String?
        get() = productDetails?.oneTimePurchaseOfferDetails?.formattedPrice

    fun start() {
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProduct()
                    restorePurchases()
                } else {
                    log("Billing unavailable: ${result.debugMessage}")
                }
            }
            override fun onBillingServiceDisconnected() { /* reconnect lazily on next call */ }
        })
    }

    private fun queryProduct() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(Entitlements.PRO_PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()
        client.queryProductDetailsAsync(params) { result, list ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                productDetails = list.firstOrNull()
                if (productDetails == null) log("Pro product not found (create '${Entitlements.PRO_PRODUCT_ID}' in Play Console)")
            } else log("Product query failed: ${result.debugMessage}")
        }
    }

    /** Restores a previous purchase (e.g. after reinstall) and updates the cached flag. */
    fun restorePurchases() {
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        ) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val owned = purchases.any {
                    it.products.contains(Entitlements.PRO_PRODUCT_ID) &&
                        it.purchaseState == Purchase.PurchaseState.PURCHASED
                }
                purchases.forEach { handlePurchase(it) }
                if (!owned) setPro(false)
            }
        }
    }

    /** Launch the purchase flow. Returns false if the product isn't ready yet. */
    fun launchPurchase(activity: Activity): Boolean {
        val details = productDetails ?: run { log("Pro not available yet — try again in a moment"); start(); return false }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()
        val result = client.launchBillingFlow(activity, params)
        return result.responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { handlePurchase(it) }
            BillingClient.BillingResponseCode.USER_CANCELED -> log("Purchase canceled")
            else -> log("Purchase failed: ${result.debugMessage}")
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (!purchase.products.contains(Entitlements.PRO_PRODUCT_ID)) return
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        if (!purchase.isAcknowledged) {
            client.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            ) { ack ->
                if (ack.responseCode == BillingClient.BillingResponseCode.OK) setPro(true)
            }
        } else {
            setPro(true)
        }
    }

    private fun setPro(value: Boolean) {
        if (settings.isPro != value) {
            settings.isPro = value
            onProChanged(value)
        }
        if (value) log("Facedynamics Pro active")
    }

    fun end() { client.endConnection() }
}

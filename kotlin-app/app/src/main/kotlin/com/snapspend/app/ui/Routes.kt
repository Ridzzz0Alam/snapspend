package com.snapspend.app.ui

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object LogRoute

@Serializable
data object InsightsRoute

@Serializable
data object SettingsRoute

@Serializable
data object ItemsRoute

@Serializable
data class ItemHistoryRoute(
    val key: String,
)

@Serializable
data object NotificationsRoute

@Serializable
data object OfflineRoute

@Serializable
data object BalanceRoute

@Serializable
data class BalanceCardRoute(
    val card: String? = null,
)

/** No card: a new one. */
@Serializable
data class CardEditRoute(
    val card: String? = null,
)

@Serializable
data class BalanceEntryRoute(
    val kind: String? = null,
    val card: String? = null,
    val currency: String? = null,
)

@Serializable
data class TransfersRoute(
    val month: String? = null,
)

@Serializable
data class ExpenseNewRoute(
    val mode: String? = null,
)

@Serializable
data class ReceiptRoute(
    val id: String,
)

@Serializable
data class ReviewRoute(
    val jobId: String,
)

@Serializable
data object SyncSettingsRoute

@Serializable
data object DeveloperRoute

@Serializable
data class WalletCloudRoute(
    val id: String,
)

@Serializable
data class WalletMatchRoute(
    val id: String,
)

@Serializable
data object SettingsWalletRoute

@Serializable
data object SettingsLlmRoute

@Serializable
data object SettingsCategoriesRoute

@Serializable
data object SettingsStoresRoute

@Serializable
data object SettingsPhotosRoute

@Serializable
data object SettingsWhatsNewRoute

@Serializable
data object SettingsBackupRoute

@Serializable
data object SettingsDailyTotalRoute

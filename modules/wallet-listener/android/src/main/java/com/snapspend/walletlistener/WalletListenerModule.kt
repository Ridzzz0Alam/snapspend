package com.snapspend.walletlistener

import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/** JS side: `modules/wallet-listener/src/index.ts`. */
class WalletListenerModule : Module() {
  private val context
    get() = requireNotNull(appContext.reactContext) { "No React context" }

  override fun definition() = ModuleDefinition {
    Name("WalletListener")

    /** True once the owner has switched on notification access for Snap Spend. */
    Function("hasAccess") {
      NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }

    /** Opens Android's notification access list. */
    Function("openAccessSettings") {
      val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
    }

    /** Opens Snap Spend's App info (for "Allow restricted settings" on Android 13+). */
    Function("openAppInfo") {
      val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(android.net.Uri.parse("package:" + context.packageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
    }

    /** Queued notifications, oldest first, as JSON strings. */
    Function("readQueue") {
      WalletQueue.read(context)
    }

    /** Drops the first `count` queued notifications after the app saved them. */
    Function("dropQueue") { count: Int ->
      WalletQueue.drop(context, count)
    }
  }
}

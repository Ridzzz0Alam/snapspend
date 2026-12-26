package com.snapspend.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import com.snapspend.app.R
import com.snapspend.core.misc.StoreLogo
import com.snapspend.core.misc.storeVisual

private const val STORE_ICON_PX = 192

/** The picture of a logo (D152): square, filled to the edge, so a circle can be cut from it. */
@DrawableRes
fun storeLogoRes(logo: StoreLogo): Int =
    when (logo) {
        StoreLogo.SPAR -> R.drawable.store_spar
        StoreLogo.ALDI -> R.drawable.store_aldi
        StoreLogo.TESCO -> R.drawable.store_tesco
        StoreLogo.LIDL -> R.drawable.store_lidl
        StoreLogo.PENNY -> R.drawable.store_penny
        StoreLogo.AUCHAN -> R.drawable.store_auchan
        StoreLogo.ROSSMANN -> R.drawable.store_rossmann
        StoreLogo.DM -> R.drawable.store_dm
        StoreLogo.TEDI -> R.drawable.store_tedi
        StoreLogo.TELEKOM -> R.drawable.store_telekom
        StoreLogo.YETTEL -> R.drawable.store_yettel
        StoreLogo.ELEVENLABS -> R.drawable.store_elevenlabs
        StoreLogo.GOOGLE_CLOUD -> R.drawable.store_google_cloud
        StoreLogo.GOOGLE_PLAY -> R.drawable.store_google_play
        StoreLogo.GOOGLE -> R.drawable.store_google
        StoreLogo.MCDONALDS -> R.drawable.store_mcdonalds
        StoreLogo.UNIDEB -> R.drawable.store_unideb
        StoreLogo.MUJEGPALYA -> R.drawable.store_mujegpalya
        StoreLogo.KOHINOOR -> R.drawable.store_kohinoor
        StoreLogo.KASHMIRI -> R.drawable.store_kashmiri
        StoreLogo.MIDOS -> R.drawable.store_midos
        StoreLogo.MARKET_POINT -> R.drawable.store_market_point
        StoreLogo.JO_ASIA -> R.drawable.store_jo_asia
        StoreLogo.MAV -> R.drawable.store_mav
        StoreLogo.ASIA_MART -> R.drawable.store_asia_mart
    }

/** The store's logo, or its initials, in a circle, for Android's own notifications. */
fun storeIconBitmap(
    context: Context,
    store: String,
): Bitmap {
    val visual = storeVisual(store)
    val icon = Bitmap.createBitmap(STORE_ICON_PX, STORE_ICON_PX, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(icon)
    val half = STORE_ICON_PX / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val logo = visual.logo?.let { BitmapFactory.decodeResource(context.resources, storeLogoRes(it)) }
    if (logo != null) {
        val square = Bitmap.createScaledBitmap(logo, STORE_ICON_PX, STORE_ICON_PX, true)
        paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        canvas.drawCircle(half, half, half, paint)
        return icon
    }
    paint.color = Color.parseColor(visual.color)
    canvas.drawCircle(half, half, half, paint)
    paint.color = Color.WHITE
    paint.textSize = STORE_ICON_PX * 0.4f
    paint.textAlign = Paint.Align.CENTER
    paint.typeface = Typeface.DEFAULT_BOLD
    canvas.drawText(visual.initials, half, half - (paint.ascent() + paint.descent()) / 2, paint)
    return icon
}

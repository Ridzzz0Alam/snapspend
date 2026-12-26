package com.snapspend.app.ui.components

import androidx.annotation.DrawableRes
import com.snapspend.app.R
import com.snapspend.core.misc.StoreLogo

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
    }

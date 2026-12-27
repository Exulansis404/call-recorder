package io.github.exulansis404.callrecorder.data

import androidx.annotation.StringRes
import io.github.exulansis404.callrecorder.R

/** Where a call takes place: the phone line or one of the supported messaging apps. */
enum class CallSource(@param:StringRes val label: Int, vararg val packages: String) {
    PHONE(R.string.source_phone),
    WHATSAPP(R.string.source_whatsapp, "com.whatsapp", "com.whatsapp.w4b"),
    MESSENGER(R.string.source_messenger, "com.facebook.orca"),
    INSTAGRAM(R.string.source_instagram, "com.instagram.android"),
    TELEGRAM(R.string.source_telegram, "org.telegram.messenger", "org.telegram.messenger.web"),
    SIGNAL(R.string.source_signal, "org.thoughtcrime.securesms"),
    IMO(R.string.source_imo, "com.imo.android.imoim", "com.imo.android.imoimhd", "com.imo.android.imoimbeta"),
    VIBER(R.string.source_viber, "com.viber.voip"),
    OTHER(R.string.source_other);

    companion object {
        val messagingApps = entries - PHONE

        fun ofPackage(name: String?): CallSource? =
            name?.let { entries.firstOrNull { source -> name in source.packages } }

        fun ofName(name: String): CallSource = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

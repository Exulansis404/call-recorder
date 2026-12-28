package io.github.exulansis404.callrecorder.notice

import android.content.Context
import android.icu.util.ULocale
import java.util.Locale

/** What the other person is told, in English and in the main language of the country. */
object NoticeText {
    private const val ENGLISH = "en"

    private val texts = mapOf(
        ENGLISH to "This call is being recorded. If you don't agree, please tell me or hang up.",
        "ar" to "يتم تسجيل هذه المكالمة. إذا كنت لا توافق، فأخبرني أو أغلق الخط من فضلك.",
        "bn" to "এই কলটি রেকর্ড করা হচ্ছে। আপনি রাজি না হলে আমাকে বলুন অথবা কলটি কেটে দিন।",
        "cs" to "Tento hovor je nahráván. Pokud nesouhlasíte, řekněte mi to prosím nebo zavěste.",
        "da" to "Denne samtale bliver optaget. Hvis du ikke er enig, så sig det til mig eller læg på.",
        "de" to "Dieser Anruf wird aufgezeichnet. Wenn Sie nicht einverstanden sind, sagen Sie es mir bitte oder legen Sie auf.",
        "el" to "Αυτή η κλήση ηχογραφείται. Αν δεν συμφωνείτε, πείτε μου ή κλείστε το τηλέφωνο.",
        "es" to "Esta llamada se está grabando. Si no está de acuerdo, dígamelo o cuelgue, por favor.",
        "fi" to "Tämä puhelu nauhoitetaan. Jos et hyväksy sitä, kerro minulle tai katkaise puhelu.",
        "fr" to "Cet appel est enregistré. Si vous n'êtes pas d'accord, dites-le-moi ou raccrochez, s'il vous plaît.",
        "hi" to "यह कॉल रिकॉर्ड की जा रही है। अगर आप सहमत नहीं हैं, तो कृपया मुझे बताएँ या फ़ोन काट दें।",
        "id" to "Panggilan ini sedang direkam. Jika Anda tidak setuju, beri tahu saya atau tutup telepon.",
        "it" to "Questa chiamata viene registrata. Se non è d'accordo, me lo dica o riagganci, per favore.",
        "ja" to "この通話は録音されています。同意されない場合は、お知らせいただくか、電話をお切りください。",
        "ko" to "이 통화는 녹음되고 있습니다. 동의하지 않으시면 말씀해 주시거나 전화를 끊어 주세요.",
        "ms" to "Panggilan ini sedang dirakam. Jika anda tidak bersetuju, sila beritahu saya atau letakkan telefon.",
        "nb" to "Denne samtalen blir tatt opp. Hvis du ikke er enig, si fra til meg eller legg på.",
        "ne" to "यो कल रेकर्ड भइरहेको छ। तपाईं सहमत हुनुहुन्न भने कृपया मलाई भन्नुहोस् वा फोन राख्नुहोस्।",
        "nl" to "Dit gesprek wordt opgenomen. Als u het daar niet mee eens bent, zeg het me dan of hang op.",
        "pl" to "Ta rozmowa jest nagrywana. Jeśli się nie zgadzasz, powiedz mi o tym lub rozłącz się.",
        "pt" to "Esta chamada está sendo gravada. Se não concordar, por favor me avise ou desligue.",
        "ru" to "Этот разговор записывается. Если вы не согласны, скажите мне об этом или положите трубку.",
        "sv" to "Det här samtalet spelas in. Om du inte går med på det, säg till mig eller lägg på.",
        "tr" to "Bu görüşme kaydediliyor. Kabul etmiyorsanız lütfen bana söyleyin veya telefonu kapatın.",
        "ur" to "یہ کال ریکارڈ کی جا رہی ہے۔ اگر آپ متفق نہیں ہیں تو براہِ کرم مجھے بتائیں یا فون بند کر دیں۔",
        "zh" to "本次通话正在录音。如果您不同意，请告诉我或挂断电话。",
    )

    /** The languages to use where the phone is now, English first. */
    fun languages(context: Context): List<Locale> {
        val country = CountryRules.country(context) ?: return listOf(Locale.ENGLISH)
        val local = ULocale.addLikelySubtags(ULocale("und_$country")).language.let { if (it == "no") "nb" else it }
        return listOfNotNull(Locale.ENGLISH, Locale(local, country).takeIf { local != ENGLISH && local in texts })
    }

    fun of(language: Locale): String = texts.getValue(language.language.let { if (it == "in") "id" else it })

    /** To be read aloud by the user. */
    fun all(context: Context): String = languages(context).joinToString("\n") { "“${of(it)}”" }
}

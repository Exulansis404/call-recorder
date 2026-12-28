package io.github.exulansis404.callrecorder.notice

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/** What the law of a country means for the app. The order goes from the mildest to the strictest. */
enum class Rule {
    /** The user decides whether the other person is told. */
    FREE,

    /** The other person has to be told, also when the country is not known. */
    NOTICE,

    /** Calls are not recorded at all. */
    OFF,
}

/** Decides by country. The country comes from the mobile network, so no location is needed. */
object CountryRules {
    private val off = mapOf("QA" to "974", "AE" to "971", "SA" to "966", "BH" to "973", "OM" to "968")

    private val free = mapOf(
        "BD" to "880", "IN" to "91", "GB" to "44", "IE" to "353", "NZ" to "64", "JP" to "81", "KR" to "82",
        "TW" to "886", "HK" to "852", "IT" to "39", "ES" to "34", "NL" to "31", "BE" to "32", "PL" to "48",
        "CZ" to "420", "DK" to "45", "NO" to "47", "SE" to "46", "FI" to "358", "BR" to "55", "AR" to "54",
        "MX" to "52", "ZA" to "27",
        // Shares its code with the USA, where some states need a notice.
        "CA" to "",
    )

    /** The two-letter code of the country the phone is in, or null. */
    fun country(context: Context): String? {
        val phone = context.getSystemService(TelephonyManager::class.java) ?: return null
        return phone.networkCountryIso.ifBlank { phone.simCountryIso }.uppercase(Locale.ROOT).ifBlank { null }
    }

    fun here(context: Context): Rule = when (country(context)) {
        in off -> Rule.OFF
        in free -> Rule.FREE
        else -> Rule.NOTICE
    }

    /** The stricter rule of the two countries, as far as [number] shows where the other person is. */
    fun forCall(context: Context, number: String?): Rule = maxOf(here(context), ofNumber(number))

    private fun ofNumber(number: String?): Rule {
        val digits = number.orEmpty().filter { it.isDigit() || it == '+' }
        val international = when {
            digits.startsWith("+") -> digits.drop(1)
            digits.startsWith("00") -> digits.drop(2)
            else -> return Rule.FREE
        }
        return when {
            off.values.any(international::startsWith) -> Rule.OFF
            free.values.any { it.isNotEmpty() && international.startsWith(it) } -> Rule.FREE
            else -> Rule.NOTICE
        }
    }
}

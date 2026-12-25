package com.example.data

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale
import java.util.TimeZone

data class RegionZone(
    val code: String,
    val countryName: String,
    val dataCenterZone: String,
    val serverHost: String
)

object MiRegions {
    val zones: List<RegionZone> = listOf(
        RegionZone("BD", "Bangladesh", "Global / SG", "unlock.update.intl.miui.com"),
        RegionZone("IN", "India", "India", "in-unlock.update.intl.miui.com"),
        RegionZone("SG", "Global / SG", "Global / SG", "unlock.update.intl.miui.com"),
        RegionZone("EU", "Europe", "Europe", "eu-unlock.update.intl.miui.com"),
        RegionZone("RU", "Russia", "Russia", "ru-unlock.update.intl.miui.com"),
        RegionZone("CN", "China", "China", "unlock.update.miui.com")
    )

    private val euCountries = setOf(
        "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR",
        "DE", "GR", "HU", "IE", "IT", "LV", "LT", "LU", "MT", "NL",
        "PL", "PT", "RO", "SK", "SI", "ES", "SE", "GB", "UK", "CH", "NO"
    )

    fun byCode(code: String): RegionZone =
        zones.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: zones.first()

    /**
     * Automatically determines the closest Xiaomi data center zone from device SIM/network ISO,
     * timezone, and locale without manual region selection.
     */
    fun detectAutoRegion(context: Context): RegionZone {
        val tm = runCatching {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()

        val candidates = listOfNotNull(
            tm?.networkCountryIso?.uppercase(Locale.US)?.takeIf { it.length == 2 },
            tm?.simCountryIso?.uppercase(Locale.US)?.takeIf { it.length == 2 },
            Locale.getDefault().country.uppercase(Locale.US).takeIf { it.length == 2 }
        )

        for (iso in candidates) {
            when {
                iso == "BD" -> return byCode("BD")
                iso == "IN" -> return byCode("IN")
                iso == "RU" || iso == "BY" || iso == "KZ" -> return byCode("RU")
                iso == "CN" -> return byCode("CN")
                iso in euCountries -> return byCode("EU")
                iso in setOf("SG", "MY", "TH", "ID", "PH", "VN", "PK", "LK", "NP", "MM") -> {
                    return byCode(if (iso == "BD") "BD" else "SG")
                }
            }
        }

        val tz = TimeZone.getDefault().id
        return when {
            tz.contains("Dhaka", ignoreCase = true) -> byCode("BD")
            tz.contains("Kolkata", ignoreCase = true) || tz.contains("Calcutta", ignoreCase = true) -> byCode("IN")
            tz.contains("Moscow", ignoreCase = true) -> byCode("RU")
            tz.contains("Shanghai", ignoreCase = true) || tz.contains("Beijing", ignoreCase = true) || tz.contains("Chongqing", ignoreCase = true) -> byCode("CN")
            tz.startsWith("Europe/", ignoreCase = true) -> byCode("EU")
            else -> byCode("SG")
        }
    }
}

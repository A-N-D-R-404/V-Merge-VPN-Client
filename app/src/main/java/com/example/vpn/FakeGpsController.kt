package com.example.vpn

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import com.example.data.AppLogStore
import com.example.data.CountryResolver
import org.json.JSONObject
import java.util.Locale

data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val countryCode: String,
    val city: String = "",
    val isExactExitIp: Boolean = false
)

sealed interface FakeGpsStatus {
    data object Inactive : FakeGpsStatus
    data object PermissionRequired : FakeGpsStatus
    data class Active(val point: GeoPoint) : FakeGpsStatus
    data class Error(val message: String) : FakeGpsStatus
}

object FakeGpsController {

    private val TARGET_PROVIDERS = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER
    )

    private val COUNTRY_COORDINATES: Map<String, Triple<Double, Double, String>> = mapOf(
        "AE" to Triple(25.2048, 55.2708, "Dubai"),
        "AL" to Triple(41.3275, 19.8187, "Tirana"),
        "AM" to Triple(40.1792, 44.4991, "Yerevan"),
        "AR" to Triple(-34.6037, -58.3816, "Buenos Aires"),
        "AT" to Triple(48.2082, 16.3738, "Vienna"),
        "AU" to Triple(-33.8688, 151.2093, "Sydney"),
        "AZ" to Triple(40.4093, 49.8671, "Baku"),
        "BA" to Triple(43.8563, 18.4131, "Sarajevo"),
        "BE" to Triple(50.8503, 4.3517, "Brussels"),
        "BG" to Triple(42.6977, 23.3219, "Sofia"),
        "BR" to Triple(-23.5505, -46.6333, "Sao Paulo"),
        "BY" to Triple(53.9006, 27.5590, "Minsk"),
        "CA" to Triple(43.6532, -79.3832, "Toronto"),
        "CH" to Triple(47.3769, 8.5417, "Zurich"),
        "CL" to Triple(-33.4489, -70.6693, "Santiago"),
        "CN" to Triple(31.2304, 121.4737, "Shanghai"),
        "CO" to Triple(4.7110, -74.0721, "Bogota"),
        "CY" to Triple(35.1856, 33.3823, "Nicosia"),
        "CZ" to Triple(50.0755, 14.4378, "Prague"),
        "DE" to Triple(50.1109, 8.6821, "Frankfurt"),
        "DK" to Triple(55.6761, 12.5683, "Copenhagen"),
        "EE" to Triple(59.4370, 24.7536, "Tallinn"),
        "EG" to Triple(30.0444, 31.2357, "Cairo"),
        "ES" to Triple(40.4168, -3.7038, "Madrid"),
        "FI" to Triple(60.1699, 24.9384, "Helsinki"),
        "FR" to Triple(48.8566, 2.3522, "Paris"),
        "GB" to Triple(51.5074, -0.1278, "London"),
        "GE" to Triple(41.7151, 44.8271, "Tbilisi"),
        "GR" to Triple(37.9838, 23.7275, "Athens"),
        "HK" to Triple(22.3193, 114.1694, "Hong Kong"),
        "HR" to Triple(45.8150, 15.9819, "Zagreb"),
        "HU" to Triple(47.4979, 19.0402, "Budapest"),
        "ID" to Triple(-6.2088, 106.8456, "Jakarta"),
        "IE" to Triple(53.3498, -6.2603, "Dublin"),
        "IL" to Triple(32.0853, 34.7818, "Tel Aviv"),
        "IN" to Triple(19.0760, 72.8777, "Mumbai"),
        "IR" to Triple(35.6892, 51.3890, "Tehran"),
        "IS" to Triple(64.1466, -21.9426, "Reykjavik"),
        "IT" to Triple(45.4642, 9.1900, "Milan"),
        "JP" to Triple(35.6762, 139.6503, "Tokyo"),
        "KG" to Triple(42.8746, 74.5698, "Bishkek"),
        "KR" to Triple(37.5665, 126.9780, "Seoul"),
        "KZ" to Triple(43.2220, 76.8512, "Almaty"),
        "LT" to Triple(54.6872, 25.2797, "Vilnius"),
        "LU" to Triple(49.6116, 6.1319, "Luxembourg"),
        "LV" to Triple(56.9496, 24.1052, "Riga"),
        "MD" to Triple(47.0105, 28.8638, "Chisinau"),
        "ME" to Triple(42.4304, 19.2594, "Podgorica"),
        "MK" to Triple(41.9981, 21.4254, "Skopje"),
        "MO" to Triple(22.1987, 113.5439, "Macau"),
        "MX" to Triple(19.4326, -99.1332, "Mexico City"),
        "MY" to Triple(3.1390, 101.6869, "Kuala Lumpur"),
        "NL" to Triple(52.3676, 4.9041, "Amsterdam"),
        "NO" to Triple(59.9139, 10.7522, "Oslo"),
        "NZ" to Triple(-36.8509, 174.7645, "Auckland"),
        "PA" to Triple(8.9824, -79.5199, "Panama City"),
        "PH" to Triple(14.5995, 120.9842, "Manila"),
        "PL" to Triple(52.2297, 21.0122, "Warsaw"),
        "PR" to Triple(18.4655, -66.1057, "San Juan"),
        "PT" to Triple(38.7223, -9.1393, "Lisbon"),
        "RO" to Triple(44.4268, 26.1025, "Bucharest"),
        "RS" to Triple(44.7866, 20.4489, "Belgrade"),
        "RU" to Triple(55.7558, 37.6173, "Moscow"),
        "SE" to Triple(59.3293, 18.0686, "Stockholm"),
        "SG" to Triple(1.3521, 103.8198, "Singapore"),
        "SI" to Triple(46.0569, 14.5058, "Ljubljana"),
        "SK" to Triple(48.1486, 17.1077, "Bratislava"),
        "TH" to Triple(13.7563, 100.5018, "Bangkok"),
        "TJ" to Triple(38.5598, 68.7870, "Dushanbe"),
        "TM" to Triple(37.9601, 58.3261, "Ashgabat"),
        "TR" to Triple(41.0082, 28.9784, "Istanbul"),
        "TW" to Triple(25.0330, 121.5654, "Taipei"),
        "UA" to Triple(50.4501, 30.5234, "Kyiv"),
        "US" to Triple(40.7128, -74.0060, "New York"),
        "UZ" to Triple(41.2995, 69.2401, "Tashkent"),
        "VN" to Triple(21.0285, 105.8542, "Hanoi"),
        "XK" to Triple(42.6629, 21.1655, "Pristina"),
        "ZA" to Triple(-26.2041, 28.0473, "Johannesburg")
    )

    fun coordinatesForCountry(countryCode: String?): GeoPoint? {
        val code = CountryResolver.normalizeIsoCode(countryCode) ?: return null
        val entry = COUNTRY_COORDINATES[code] ?: return null
        return GeoPoint(
            latitude = entry.first,
            longitude = entry.second,
            countryCode = code,
            city = entry.third,
            isExactExitIp = false
        )
    }

    fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0 &&
            !(lat == 0.0 && lon == 0.0)

    fun parseExitGeoFromCloudflareMeta(json: String): GeoPoint? = runCatching {
        if (json.isBlank()) return null
        val obj = JSONObject(json)
        val code = CountryResolver.normalizeIsoCode(obj.optString("country", "")) ?: return null
        val lat = parseJsonDouble(obj, "latitude") ?: return null
        val lon = parseJsonDouble(obj, "longitude") ?: return null
        if (!isValidCoordinate(lat, lon)) return null
        GeoPoint(
            latitude = lat,
            longitude = lon,
            countryCode = code,
            city = obj.optString("city", "").trim(),
            isExactExitIp = true
        )
    }.getOrNull()

    fun parseExitGeoFromIpWhoIs(json: String): GeoPoint? = runCatching {
        if (json.isBlank()) return null
        val obj = JSONObject(json)
        if (obj.has("success") && !obj.optBoolean("success", false)) return null
        val code = CountryResolver.normalizeIsoCode(obj.optString("country_code", "")) ?: return null
        val lat = parseJsonDouble(obj, "latitude") ?: return null
        val lon = parseJsonDouble(obj, "longitude") ?: return null
        if (!isValidCoordinate(lat, lon)) return null
        GeoPoint(
            latitude = lat,
            longitude = lon,
            countryCode = code,
            city = obj.optString("city", "").trim(),
            isExactExitIp = true
        )
    }.getOrNull()

    private fun parseJsonDouble(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.opt(key) ?: return null
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }?.takeIf { it.isFinite() }
    }

    @Suppress("DEPRECATION")
    fun isMockLocationAppSelected(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun openDeveloperOptions(context: Context): Boolean {
        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedDev = runCatching {
            context.startActivity(devIntent)
            true
        }.getOrDefault(false)
        if (openedDev) return true
        return runCatching {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false)
    }

    fun applyMockLocation(context: Context, point: GeoPoint): FakeGpsStatus {
        if (!isValidCoordinate(point.latitude, point.longitude)) {
            return FakeGpsStatus.Error("Invalid coordinates")
        }
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return FakeGpsStatus.Error("LocationManager unavailable")

        val nowMs = System.currentTimeMillis()
        val elapsedNanos = SystemClock.elapsedRealtimeNanos()
        var appliedAny = false
        var securityDenied = false
        var lastError: String? = null

        for (provider in TARGET_PROVIDERS) {
            try {
                ensureTestProvider(locationManager, provider)
                val accuracy = if (provider == LocationManager.GPS_PROVIDER) 12f else 50f
                val mockLocation = Location(provider).apply {
                    latitude = point.latitude
                    longitude = point.longitude
                    altitude = 35.0
                    bearing = 0f
                    speed = 0f
                    this.accuracy = accuracy
                    time = nowMs
                    elapsedRealtimeNanos = elapsedNanos
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        verticalAccuracyMeters = 8f
                        speedAccuracyMetersPerSecond = 0.5f
                        bearingAccuracyDegrees = 10f
                    }
                }
                locationManager.setTestProviderLocation(provider, mockLocation)
                appliedAny = true
            } catch (_: SecurityException) {
                securityDenied = true
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }

        return when {
            appliedAny -> FakeGpsStatus.Active(point)
            securityDenied -> FakeGpsStatus.PermissionRequired
            else -> FakeGpsStatus.Error(lastError ?: "Mock location failed")
        }
    }

    // Pre-API 31 branch must use Criteria constants because ProviderProperties was added in API 31
    // (their integer values match ProviderProperties.POWER_USAGE_LOW / ACCURACY_FINE / ACCURACY_COARSE).
    @Suppress("DEPRECATION")
    @SuppressLint("WrongConstant")
    private fun ensureTestProvider(locationManager: LocationManager, provider: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val props = ProviderProperties.Builder()
                    .setHasAltitudeSupport(true)
                    .setHasSpeedSupport(true)
                    .setHasBearingSupport(true)
                    .setHasNetworkRequirement(provider == LocationManager.NETWORK_PROVIDER)
                    .setHasSatelliteRequirement(provider == LocationManager.GPS_PROVIDER)
                    .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                    .setAccuracy(
                        if (provider == LocationManager.GPS_PROVIDER) {
                            ProviderProperties.ACCURACY_FINE
                        } else {
                            ProviderProperties.ACCURACY_COARSE
                        }
                    )
                    .build()
                locationManager.addTestProvider(provider, props)
            } else {
                locationManager.addTestProvider(
                    provider,
                    provider == LocationManager.NETWORK_PROVIDER,
                    provider == LocationManager.GPS_PROVIDER,
                    false,
                    false,
                    true,
                    true,
                    true,
                    Criteria.POWER_LOW,
                    if (provider == LocationManager.GPS_PROVIDER) Criteria.ACCURACY_FINE else Criteria.ACCURACY_COARSE
                )
            }
        } catch (_: IllegalArgumentException) {
            // Provider already registered as a test provider.
        }
        locationManager.setTestProviderEnabled(provider, true)
    }

    fun clearMockLocation(context: Context) {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        var removedAny = false
        for (provider in TARGET_PROVIDERS) {
            runCatching {
                locationManager.setTestProviderEnabled(provider, false)
                locationManager.removeTestProvider(provider)
                removedAny = true
            }
        }
        if (removedAny) {
            AppLogStore.info("FAKE_GPS", "Mock location cleared")
        }
    }
}

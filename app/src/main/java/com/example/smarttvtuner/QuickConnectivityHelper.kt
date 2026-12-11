package com.example.smarttvtuner

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.compose.runtime.Immutable

@Immutable
data class ConnectivityStatus(
    val isOnline: Boolean = true,
    val isEthernet: Boolean = false,
    val isWifi: Boolean = true,
    val networkLabel: String = "Wi-Fi",
    val isBluetoothEnabled: Boolean? = null
) {
    val bluetoothLabel: String
        get() = when (isBluetoothEnabled) {
            true -> "Включён"
            false -> "Выключен"
            null -> "Открыть настройки"
        }
}

object QuickConnectivityHelper {

    fun queryStatus(context: Context): ConnectivityStatus {
        val appCtx = context.applicationContext
        var isOnline = false
        var isEthernet = false
        var isWifi = false

        runCatching {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            if (caps != null) {
                isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                isOnline = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    (isEthernet || isWifi || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            }
        }

        val btOn: Boolean? = runCatching {
            val v = Settings.Global.getInt(appCtx.contentResolver, Settings.Global.BLUETOOTH_ON, -1)
            when (v) {
                1 -> true
                0 -> false
                else -> null
            }
        }.getOrNull()

        val label = when {
            isEthernet -> "Ethernet (кабель)"
            isWifi && isOnline -> "Wi-Fi подключён"
            isWifi -> "Wi-Fi (без интернета)"
            isOnline -> "Сеть подключена"
            else -> "Нет подключения"
        }

        return ConnectivityStatus(
            isOnline = isOnline,
            isEthernet = isEthernet,
            isWifi = isWifi,
            networkLabel = label,
            isBluetoothEnabled = btOn
        )
    }

    fun openWifiSettings(context: Context): Boolean {
        val appCtx = context.applicationContext
        val candidates = listOf(
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent().setComponent(
                ComponentName(
                    "com.android.tv.settings",
                    "com.android.tv.settings.connectivity.NetworkActivity"
                )
            ),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return launchFirstResolvable(appCtx, candidates)
    }

    fun openBluetoothSettings(context: Context): Boolean {
        val appCtx = context.applicationContext
        val candidates = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.android.tv.settings",
                    "com.android.tv.settings.accessories.BluetoothAccessoryActivity"
                )
            ),
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            Intent().setComponent(
                ComponentName(
                    "com.android.tv.settings",
                    "com.android.tv.settings.accessories.AddAccessoryActivity"
                )
            ),
            Intent(Settings.ACTION_SETTINGS)
        )
        return launchFirstResolvable(appCtx, candidates)
    }

    private fun launchFirstResolvable(context: Context, candidates: List<Intent>): Boolean {
        val pm = context.packageManager
        for (intent in candidates) {
            val ready = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val canResolve = runCatching { pm.resolveActivity(ready, 0) != null }.getOrDefault(false)
            if (canResolve) {
                val started = runCatching {
                    context.startActivity(ready)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }
        return false
    }
}

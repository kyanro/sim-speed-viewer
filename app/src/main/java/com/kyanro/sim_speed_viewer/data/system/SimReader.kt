package com.kyanro.sim_speed_viewer.data.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.kyanro.sim_speed_viewer.data.model.SimInfo

class SimReader(private val context: Context) {
    private val subscriptionManager = context.getSystemService(SubscriptionManager::class.java)

    fun hasPhonePermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_PHONE_STATE
    ) == PackageManager.PERMISSION_GRANTED

    fun activeDataSubscriptionId(): Int? {
        if (!hasPhonePermission()) return null
        return runCatching { SubscriptionManager.getActiveDataSubscriptionId() }
            .getOrNull()
            ?.takeUnless { it == SubscriptionManager.INVALID_SUBSCRIPTION_ID }
    }

    @SuppressLint("MissingPermission")
    fun activeSims(): List<SimInfo> {
        if (!hasPhonePermission()) return emptyList()
        val activeId = activeDataSubscriptionId()
        return runCatching {
            subscriptionManager.activeSubscriptionInfoList.orEmpty().map { info ->
                SimInfo(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex,
                    displayName = info.displayName?.toString().orEmpty(),
                    carrierName = info.carrierName?.toString().orEmpty(),
                    isActiveData = info.subscriptionId == activeId
                )
            }
        }.getOrDefault(emptyList())
    }
}

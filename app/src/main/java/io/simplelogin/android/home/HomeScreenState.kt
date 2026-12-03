package io.simplelogin.android.home

import io.simplelogin.core.model.api.Stats
import io.simplelogin.core.model.api.UserInfo
import io.simplelogin.core.model.preferences.DevicePreferences
import io.simplelogin.core.model.ui.AliasFilterMode

data class HomeScreenState(
    val userInfo: UserInfo?,
    val deviceSettings: DevicePreferences,
    val aliasFilterMode: AliasFilterMode,
    private val stats: Stats?,
) {
    companion object {
        val Default = HomeScreenState(
            userInfo = null,
            deviceSettings = DevicePreferences(),
            aliasFilterMode = AliasFilterMode.ALL,
            stats = null
        )
    }

    val displayedStats: Stats?
        get() = if (deviceSettings.showStats && aliasFilterMode == AliasFilterMode.ALL) stats else null
}

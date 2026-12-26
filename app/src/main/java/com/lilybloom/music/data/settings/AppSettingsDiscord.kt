package com.lilybloom.music.data.settings

internal fun AppSettings.setDiscordTokenImpl(value: String) {
    discordToken.value = value
    authStore.discordToken = value.ifEmpty { null }
}

internal fun AppSettings.setDiscordAccountImpl(username: String, name: String, avatar: String?) {
    discordUsername.value = username
    discordName.value = name
    discordAvatar.value = avatar.orEmpty()
    prefs.edit()
        .putString(KEY_DISCORD_USERNAME, username)
        .putString(KEY_DISCORD_NAME, name)
        .putString(KEY_DISCORD_AVATAR, avatar.orEmpty())
        .apply()
}

internal fun AppSettings.setDiscordRpcEnabledImpl(value: Boolean) {
    discordRpcEnabled.value = value
    prefs.edit().putBoolean(KEY_DISCORD_RPC_ENABLED, value).apply()
}

internal fun AppSettings.setDiscordUseDetailsImpl(value: Boolean) {
    discordUseDetails.value = value
    prefs.edit().putBoolean(KEY_DISCORD_USE_DETAILS, value).apply()
}

internal fun AppSettings.setDiscordShowAudioQualityImpl(value: Boolean) {
    discordShowAudioQuality.value = value
    prefs.edit().putBoolean(KEY_DISCORD_SHOW_AUDIO_QUALITY, value).apply()
}

internal fun AppSettings.setDiscordAdvancedModeImpl(value: Boolean) {
    discordAdvancedMode.value = value
    prefs.edit().putBoolean(KEY_DISCORD_ADVANCED_MODE, value).apply()
}

internal fun AppSettings.setDiscordStatusImpl(value: String) {
    discordStatus.value = value
    prefs.edit().putString(KEY_DISCORD_STATUS, value).apply()
}

internal fun AppSettings.setDiscordActivityTypeImpl(value: String) {
    discordActivityType.value = value
    prefs.edit().putString(KEY_DISCORD_ACTIVITY_TYPE, value).apply()
}

internal fun AppSettings.setDiscordActivityNameImpl(value: String) {
    discordActivityName.value = value
    prefs.edit().putString(KEY_DISCORD_ACTIVITY_NAME, value).apply()
}

internal fun AppSettings.setDiscordButton1TextImpl(value: String) {
    discordButton1Text.value = value
    prefs.edit().putString(KEY_DISCORD_BUTTON_1_TEXT, value).apply()
}

internal fun AppSettings.setDiscordButton1VisibleImpl(value: Boolean) {
    discordButton1Visible.value = value
    prefs.edit().putBoolean(KEY_DISCORD_BUTTON_1_VISIBLE, value).apply()
}

internal fun AppSettings.setDiscordButton2TextImpl(value: String) {
    discordButton2Text.value = value
    prefs.edit().putString(KEY_DISCORD_BUTTON_2_TEXT, value).apply()
}

internal fun AppSettings.setDiscordButton2VisibleImpl(value: Boolean) {
    discordButton2Visible.value = value
    prefs.edit().putBoolean(KEY_DISCORD_BUTTON_2_VISIBLE, value).apply()
}

internal fun AppSettings.setDiscordInfoDismissedImpl(value: Boolean) {
    discordInfoDismissed.value = value
    prefs.edit().putBoolean(KEY_DISCORD_INFO_DISMISSED, value).apply()
}

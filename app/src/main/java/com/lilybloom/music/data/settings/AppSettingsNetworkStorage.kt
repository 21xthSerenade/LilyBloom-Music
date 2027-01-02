package com.lilybloom.music.data.settings

import com.lilybloom.music.data.webdav.update

internal fun AppSettings.setWebDavUrlImpl(value: String) {
    val normalized = value.trim().trimEnd('/')
    webdavUrl.value = normalized
    prefs.edit().putString(KEY_WEBDAV_URL, normalized).apply()
    publishWebDavAuth()
}

internal fun AppSettings.setWebDavUsernameImpl(value: String) {
    val normalized = value.trim()
    webdavUsername.value = normalized
    prefs.edit().putString(KEY_WEBDAV_USERNAME, normalized).apply()
    publishWebDavAuth()
}

internal fun AppSettings.setWebDavPasswordImpl(value: String) {
    webdavPassword.value = value
    authStore.webdavPassword = value.ifEmpty { null }
    publishWebDavAuth()
}

internal fun AppSettings.clearWebDavImpl() {
    setWebDavUrl("")
    setWebDavUsername("")
    setWebDavPassword("")
}

internal fun AppSettings.setSmbHostImpl(value: String) {
    val normalized = value.trim()
    smbHost.value = normalized
    prefs.edit().putString(KEY_SMB_HOST, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbShareImpl(value: String) {
    val normalized = value.trim().trim('/')
    smbShare.value = normalized
    prefs.edit().putString(KEY_SMB_SHARE, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbBasePathImpl(value: String) {
    val normalized = value.trim().trim('/')
    smbBasePath.value = normalized
    prefs.edit().putString(KEY_SMB_BASE_PATH, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbUsernameImpl(value: String) {
    val normalized = value.trim()
    smbUsername.value = normalized
    prefs.edit().putString(KEY_SMB_USERNAME, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbPasswordImpl(value: String) {
    smbPassword.value = value
    authStore.smbPassword = value.ifEmpty { null }
    publishSmbAuth()
}

internal fun AppSettings.clearSmbImpl() {
    setSmbHost("")
    setSmbShare("")
    setSmbBasePath("")
    setSmbUsername("")
    setSmbPassword("")
}

internal fun AppSettings.publishSmbAuth() {
    if (!isPrefsInitialized || !isAuthStoreInitialized) return
    com.lilybloom.music.data.smb.SmbAuth.update(
        smbHost.value,
        smbShare.value,
        smbBasePath.value,
        smbUsername.value,
        smbPassword.value,
    )
}

internal fun AppSettings.publishWebDavAuth() {
    if (!isPrefsInitialized || !isAuthStoreInitialized) return
    com.lilybloom.music.data.webdav.WebDavAuth.update(
        webdavUrl.value,
        webdavUsername.value,
        webdavPassword.value,
    )
}

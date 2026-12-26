package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel

/** Signed-in profile for the settings header. */
internal suspend fun YtMusicRepository.accountImpl(): Result<Account> = call("account") {
    InnertubeParser.parseAccount(Innertube.accountMenu())
        ?: error("No account details")
}

/** The channels this login can act as — its own, plus any brand channels. */
internal suspend fun YtMusicRepository.accountChannelsImpl(): Result<List<AccountChannel>> = call("channels") {
    val viaInnertube = runCatching {
        InnertubeParser.parseAccountChannels(Innertube.accountsList())
    }.onFailure { Log.w(TAG, "accounts_list unavailable: ${it.message}") }
        .getOrNull()
        .orEmpty()
    if (viaInnertube.isNotEmpty()) return@call viaInnertube
    InnertubeParser.parseAccountChannels(Innertube.accountSwitcher())
}


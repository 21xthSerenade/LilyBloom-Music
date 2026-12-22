package com.lilybloom.music.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether a YouTube account is signed in, as one flow for the whole process. */
object SignedIn {

    @Volatile private var state: MutableStateFlow<Boolean>? = null

    fun state(context: Context): MutableStateFlow<Boolean> =
        state ?: synchronized(this) {
            state ?: MutableStateFlow(AuthStore(context.applicationContext).isSignedIn).also { state = it }
        }
}

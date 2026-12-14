package com.fantasyanalyzer.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

// Where you were in the app (section, sub-tabs, Leaders and Scoring choices), kept across restarts.
// Plain preferences: nothing here is sensitive.

@Composable
private fun uiPrefs(): SharedPreferences {
    val context = LocalContext.current
    return remember { context.applicationContext.getSharedPreferences("ui_state", Context.MODE_PRIVATE) }
}

/** An Int that survives the app closing. */
@Composable
fun rememberSavedInt(key: String, default: Int): MutableState<Int> {
    val prefs = uiPrefs()
    val state = remember(key) { mutableStateOf(prefs.getInt(key, default)) }
    LaunchedEffect(key, state.value) { prefs.edit().putInt(key, state.value).apply() }
    return state
}

/** A String that survives the app closing. */
@Composable
fun rememberSavedString(key: String, default: String): MutableState<String> {
    val prefs = uiPrefs()
    val state = remember(key) { mutableStateOf(prefs.getString(key, default) ?: default) }
    LaunchedEffect(key, state.value) { prefs.edit().putString(key, state.value).apply() }
    return state
}

/** A Boolean that survives the app closing. */
@Composable
fun rememberSavedBoolean(key: String, default: Boolean): MutableState<Boolean> {
    val prefs = uiPrefs()
    val state = remember(key) { mutableStateOf(prefs.getBoolean(key, default)) }
    LaunchedEffect(key, state.value) { prefs.edit().putBoolean(key, state.value).apply() }
    return state
}

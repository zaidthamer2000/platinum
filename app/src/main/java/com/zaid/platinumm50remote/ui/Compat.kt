package com.zaid.platinumm50remote.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.StateFlow

/** Thin wrapper so screens read the same everywhere. */
@Composable
fun <T> StateFlow<T>.collectAsStateCompat(): State<T> = collectAsState()

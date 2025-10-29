package com.github.frederikpietzko.utils

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors


val Dispatchers.LOOM: CoroutineDispatcher get() =
    Executors.newSingleThreadExecutor().asCoroutineDispatcher()
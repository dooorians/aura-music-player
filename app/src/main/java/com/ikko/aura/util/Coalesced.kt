package com.ikko.aura.util

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform

/**
 * A flow that gives at most one value in [gapMs]: the first at once, and then, after the gap, the last of what came meanwhile. A burst is one
 * value, and the last of it is never lost.
 */
fun <T> Flow<T>.coalesced(gapMs: Long): Flow<T> = conflate().transform { value ->
    emit(value)
    delay(gapMs)
}

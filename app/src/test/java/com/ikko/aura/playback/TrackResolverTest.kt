package com.ikko.aura.playback

import com.ikko.aura.source.TrackKey
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackResolverTest {
    @Test
    fun `candidates are looked up off the caller's thread`() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { Thread(it, "resolver") }
        val seenOn = AtomicReference<String>()
        val resolver = TrackResolver(
            bindings = { seenOn.set(Thread.currentThread().name.substringBefore(" @")); emptyList() },
            providers = emptyMap(),
            resolveContext = executor.asCoroutineDispatcher(),
        )
        resolver.candidates(TrackKey("1"))
        executor.shutdown()
        assertEquals("resolver", seenOn.get())
    }
}

package io.smileinspector.ams.scope

import jakarta.inject.Singleton
import jakarta.annotation.PreDestroy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.CoroutineContext

@Singleton
class AppCoroutineScope : CoroutineScope {
    private val job = SupervisorJob()
    override val coroutineContext: CoroutineContext = Dispatchers.IO + job

    @PreDestroy
    fun shutdown() {
        job.cancel()
    }
}

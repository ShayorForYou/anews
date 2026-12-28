package com.shayor.anews.data

import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class Refused(val code: Int, val wait: Long = 0) : IOException("HTTP $code")

/**
 * Threads for work nobody is waiting for with a finger on the screen. The system gives them only what the interface leaves
 * over, so loading feeds can't make a swipe stutter.
 */
internal fun background(threads: Int, name: String): CoroutineDispatcher = Executors.newFixedThreadPool(threads) { work ->
    Thread({
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        work.run()
    }, name).apply { isDaemon = true }
}.asCoroutineDispatcher()

fun httpClient(cache: File): OkHttpClient = OkHttpClient.Builder()
    .cache(Cache(cache, 16L * 1024 * 1024))
    .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS)
    .addInterceptor { chain ->
        val request = chain.request()
        chain.proceed(if (request.header("User-Agent") != null) request else request.newBuilder().header("User-Agent", AGENT).build())
    }
    .build()

const val AGENT = "Anews/1.0 (Android)"
/** Some publishers only send their pages to something that looks like a browser. */
const val BROWSER = "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"

/** Runs a request off the main thread. Cancelling the coroutine interrupts it. */
suspend fun <T> OkHttpClient.fetch(request: Request, on: CoroutineDispatcher = Dispatchers.IO, read: (Response) -> T): T = runInterruptible(on) {
    newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw Refused(response.code, (response.header("Retry-After")?.toLongOrNull() ?: 0) * 1000)
        read(response)
    }
}

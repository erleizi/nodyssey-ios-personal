package io.github.nodyssey.data.tools

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ReferenceExchangeRate(
    val base: String,
    val target: String,
    val rate: Double,
    val date: String,
    val fetchedAtMillis: Long,
)

data class ExchangeRateResult(
    val quote: ReferenceExchangeRate?,
    val fromCache: Boolean = false,
    /** Explicitly distinguish a failed refresh from a successful cached hit. */
    val refreshFailed: Boolean = false,
)

/** Public reference rates only: the injected transport MUST have no cookie jar, signature or referer. */
class ReferenceExchangeRateRepository(
    private val http: HttpTransport,
    private val dataStore: DataStore<Preferences>,
    private val clock: AppClock = AppClock.System,
    private val dispatchers: AppDispatchers = AppDispatchers(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    suspend fun latest(base: String, target: String, forceRefresh: Boolean = false): ExchangeRateResult {
        require(base in VpsValueCalculator.currencies && target in VpsValueCalculator.currencies)
        if (base == target) return ExchangeRateResult(ReferenceExchangeRate(base, target, 1.0, "", clock.nowMillis()))
        return mutex.withLock {
            val pair = "$base/$target"
            val saved = runCatching { decode(dataStore.data.first()[KEY])[pair] }.getOrElse {
                if (it is CancellationException) throw it
                null
            }?.takeIf { valid(it, base, target) }
            val age = saved?.let { clock.nowMillis() - it.fetchedAtMillis }
            if (!forceRefresh && saved != null && age != null && age in 0 until CACHE_MILLIS) {
                return@withLock ExchangeRateResult(saved, fromCache = true)
            }
            try {
                val quote = withContext(dispatchers.io) {
                    withTimeout(15_000) {
                        val response = http.execute(
                            HttpRequest(
                                url = "$ENDPOINT/${base.lowercase()}/${target.lowercase()}",
                                headers = mapOf("Accept" to "application/json"),
                            ),
                        )
                        check(response.isSuccessful && response.body.length <= 128_000)
                        val payload = json.decodeFromString<Payload>(response.body)
                        check(payload.base == base && payload.quote == target)
                        val rate = ReferenceExchangeRate(base, target, payload.rate, payload.date, clock.nowMillis())
                        check(valid(rate, base, target))
                        rate
                    }
                }
                // A storage problem must not discard a rate successfully returned by the service.
                try {
                    dataStore.edit { prefs ->
                        val entries = decode(prefs[KEY]).toMutableMap()
                        entries[pair] = quote
                        prefs[KEY] = json.encodeToString(entries)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The result remains usable for this open calculator.
                }
                ExchangeRateResult(quote)
            } catch (e: CancellationException) {
                // A timeout is an operational failure, but caller cancellation must propagate.
                if (e is kotlinx.coroutines.TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    ExchangeRateResult(saved, fromCache = saved != null, refreshFailed = true)
                } else {
                    throw e
                }
            } catch (_: Exception) {
                ExchangeRateResult(saved, fromCache = saved != null, refreshFailed = true)
            }
        }
    }

    private fun valid(quote: ReferenceExchangeRate, base: String, target: String): Boolean =
        quote.base == base && quote.target == target && quote.rate.isFinite() && quote.rate > 0 &&
            runCatching {
                LocalDate.parse(quote.date)
                true
            }.getOrDefault(false)

    private fun decode(raw: String?): Map<String, ReferenceExchangeRate> =
        raw?.let { runCatching { json.decodeFromString<Map<String, ReferenceExchangeRate>>(it) }.getOrNull() }.orEmpty()

    @Serializable
    private data class Payload(val base: String, val quote: String, val date: String, val rate: Double)

    companion object {
        const val SOURCE = "Frankfurter"
        const val ENDPOINT = "https://api.frankfurter.dev/v2/rate"
        private const val CACHE_MILLIS = 6 * 60 * 60 * 1000L
        private val KEY = stringPreferencesKey("reference_exchange_rates_v1")
    }
}

package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Event
import com.mustafadroid.app.core.Item
import com.mustafadroid.app.core.Place
import com.mustafadroid.app.core.zoneState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Konum. İzin denetimi her girişte yapılır. */
@SuppressLint("MissingPermission")
class Places(private val context: Context) {
    private val lm = context.getSystemService(LocationManager::class.java)
    private fun Location.place() = Place(latitude, longitude)

    private fun allowed() = Accesses.foregroundLocation(context) && LocationManagerCompat.isLocationEnabled(lm)

    /** Son bilinen konum; en çok 15 dakikalık. */
    fun last(): Place? {
        if (!allowed()) return null
        val limit = System.currentTimeMillis() - 15 * 60_000
        return lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.filter { it.time > limit }.maxByOrNull { it.time }?.place()
    }

    suspend fun current(): Place {
        if (!Accesses.foregroundLocation(context)) error("izin eksik: ${Accesses.title(Access.LOCATION)}")
        if (!allowed()) error("telefonun konumu kapalı")
        for (provider in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { it in lm.getProviders(true) }) {
            val got = CompletableDeferred<Location?>()
            LocationManagerCompat.getCurrentLocation(lm, provider, null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(context)) { got.complete(it) }
            withTimeoutOrNull(20_000) { got.await() }?.let { return it.place() }
        }
        return last() ?: error("konum alınamadı")
    }

    private val known = HashMap<String, String>()
    private var watched = emptyList<Item>()
    private var listening = false
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = check(location.place())
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
        @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    }

    /** Denetleme sıklığı değişince dinleme yeni süreyle açılır. */
    @Synchronized fun retime() { if (listening) { lm.removeUpdates(listener); listening = false; watch(watched) } }

    @Synchronized fun watch(items: List<Item>) {
        watched = items
        val keys = items.map(::key).toSet()
        known.keys.retainAll(keys)
        val want = items.isNotEmpty() && Accesses.foregroundLocation(context)
        if (want == listening) return
        listening = want
        if (!want) { lm.removeUpdates(listener); return }
        for (p in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { it in lm.allProviders })
            runCatching { lm.requestLocationUpdates(p, (Engine.store.settings.value["location_rate"]?.toLongOrNull() ?: 120) * 1000, 50f, listener, Looper.getMainLooper()) }
                .onFailure { Engine.store.addLog("Hata, konum: ${it.message}") }
    }

    private fun key(i: Item) = "${i["place"]}|${i["radius"]}"

    @Synchronized private fun check(here: Place) {
        for (i in watched.distinctBy(::key)) {
            val target = Place.parse(i["place"]) ?: continue
            val now = zoneState(here.distanceTo(target), i["radius"].toDoubleOrNull() ?: continue) ?: continue
            val old = known.put(key(i), now)
            // İlk ölçüm yalnız başlangıç durumudur.
            if (old != null && old != now) Engine.fire(Event("location", mapOf("state" to now, "place" to i["place"], "radius" to i["radius"])))
        }
    }
}

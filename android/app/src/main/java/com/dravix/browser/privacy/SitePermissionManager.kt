package com.dravix.browser.privacy

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.dravix.browser.data.SitePermission
import com.dravix.browser.data.SitePermissionDao
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume

enum class SiteFeature(val label: String, val androidPermissions: Array<String>) {
    CAMERA("camera", arrayOf(Manifest.permission.CAMERA)),
    MICROPHONE("microphone", arrayOf(Manifest.permission.RECORD_AUDIO)),
    LOCATION("location", arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),
}

/**
 * Decides camera, microphone and location requests from web pages: saved per-site choice first, then the default
 * (ask or block), then the Android runtime permission. Must be created in onCreate, before the activity is started.
 */
class SitePermissionManager(private val activity: ComponentActivity, private val dao: SitePermissionDao) {
    class Prompt(val origin: String, val features: List<SiteFeature>, val respond: (allow: Boolean, remember: Boolean) -> Unit)

    private val _prompt = MutableStateFlow<Prompt?>(null)
    val prompt: StateFlow<Prompt?> = _prompt

    private val mutex = Mutex()
    private var runtimeWaiter: Continuation<Map<String, Boolean>>? = null
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        runtimeWaiter?.resume(results)
        runtimeWaiter = null
    }

    /** Calls [onResult] on the main thread with the features the page may use. With [persist] false (private tabs) nothing is saved. */
    fun request(origin: String, features: List<SiteFeature>, defaultBlock: Boolean, persist: Boolean = true, onResult: (List<SiteFeature>) -> Unit) {
        activity.lifecycleScope.launch { onResult(decide(origin, features, defaultBlock, persist)) }
    }

    private suspend fun decide(origin: String, features: List<SiteFeature>, defaultBlock: Boolean, persist: Boolean): List<SiteFeature> =
        mutex.withLock {
            val allowed = ArrayList<SiteFeature>()
            val undecided = ArrayList<SiteFeature>()
            for (f in features) {
                val stored = dao.find(origin, f.name)
                when {
                    stored != null -> if (stored.allowed) allowed.add(f)
                    defaultBlock -> {}
                    else -> undecided.add(f)
                }
            }
            if (undecided.isNotEmpty()) {
                val (allow, remember) = askUser(origin, undecided)
                if (allow) allowed.addAll(undecided)
                if (remember && persist) undecided.forEach { dao.upsert(SitePermission(origin = origin, feature = it.name, allowed = allow, updatedAt = System.currentTimeMillis())) }
            }
            val missing = allowed.filter { !hasRuntime(it) }
            if (missing.isNotEmpty()) {
                requestRuntime(missing.flatMap { it.androidPermissions.toList() }.distinct().toTypedArray())
                allowed.retainAll { hasRuntime(it) }
            }
            allowed
        }

    private fun hasRuntime(f: SiteFeature) =
        f.androidPermissions.any { ContextCompat.checkSelfPermission(activity, it) == PackageManager.PERMISSION_GRANTED }

    private suspend fun askUser(origin: String, features: List<SiteFeature>): Pair<Boolean, Boolean> =
        suspendCancellableCoroutine { cont ->
            _prompt.value = Prompt(origin, features) { allow, remember ->
                _prompt.value = null
                if (cont.isActive) cont.resume(allow to remember)
            }
            cont.invokeOnCancellation { _prompt.value = null }
        }

    private suspend fun requestRuntime(permissions: Array<String>): Map<String, Boolean> =
        suspendCancellableCoroutine { cont ->
            runtimeWaiter = cont
            launcher.launch(permissions)
        }
}

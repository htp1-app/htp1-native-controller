package app.htp1.controller

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.htp1.controller.discovery.NsdDiscovery
import app.htp1.shared.Htp1Stack
import app.htp1.shared.beq.AndroidBeqCatalogStore
import app.htp1.shared.beq.BeqCatalog
import app.htp1.shared.beq.BeqCatalogRepository
import app.htp1.shared.beq.BeqCatalogEntry
import app.htp1.shared.beq.BeqRefreshResult
import app.htp1.shared.connection.AndroidNetworkMonitor
import app.htp1.shared.connection.ConnectionPhase
import app.htp1.shared.state.MsoView
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the top level of the UI should show for the current connection state. */
enum class Presentation { FIRST_RUN, CONNECTING, PROCESSOR_OFF, LIVE, TAKEOVER, OFFLINE }

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("htp1", Context.MODE_PRIVATE)

    val stack = Htp1Stack(
        scope = viewModelScope,
        networkMonitor = AndroidNetworkMonitor(application),
    )
    val controller get() = stack.controller

    private val catalogRepository =
        BeqCatalogRepository(AndroidBeqCatalogStore(application), HttpClient())

    val discovery = NsdDiscovery(application)

    /** App-level network watch, separate from the engine's retry pacing. */
    private val uiNetworkMonitor = AndroidNetworkMonitor(application)

    var mso by mutableStateOf<MsoView?>(null)
        private set
    var phase by mutableStateOf<ConnectionPhase>(ConnectionPhase.Idle)
        private set
    var host by mutableStateOf(prefs.getString("host", null))
        private set
    var lastKnownName by mutableStateOf(prefs.getString("unitName", null))
        private set
    var networkAvailable by mutableStateOf(true)
        private set
    var switchingInputId by mutableStateOf<String?>(null)
        private set
    var localVisibleInputs by mutableStateOf<Set<String>>(emptySet())
        private set
    var catalog by mutableStateOf<BeqCatalog?>(null)
        private set
    var catalogRefreshing by mutableStateOf(false)
        private set
    var toast by mutableStateOf<String?>(null)
    var beqPickerShown by mutableStateOf(false)
    var beqPickerInitialDigest by mutableStateOf<String?>(null)

    var bannerVisible by mutableStateOf(false)
        private set
    private var takeoverReached by mutableStateOf(false)
    private var hasBeenOpen = false
    private var takeoverTimer: Job? = null
    private var switchingTimer: Job? = null
    private var visibilityKey: String? = null

    init {
        observe()
        host?.let { stack.connect(it) }
        viewModelScope.launch {
            catalog = withContext(Dispatchers.Default) { catalogRepository.load() }
        }
    }

    val presentation: Presentation
        get() {
            val h = host ?: return Presentation.FIRST_RUN
            if (!networkAvailable) return Presentation.OFFLINE
            if (takeoverReached) return Presentation.TAKEOVER
            val m = mso ?: return Presentation.CONNECTING
            if (!m.powerIsOn) return Presentation.PROCESSOR_OFF
            return Presentation.LIVE
        }

    fun connectTo(newHost: String) {
        val trimmed = newHost.trim()
        if (trimmed.isEmpty()) return
        host = trimmed
        prefs.edit().putString("host", trimmed).apply()
        mso = null
        hasBeenOpen = false
        takeoverReached = false
        takeoverTimer?.cancel(); takeoverTimer = null
        stack.connect(trimmed)
    }

    fun forgetDevice() {
        stack.disconnect()
        prefs.edit().remove("host").remove("unitName").apply()
        host = null
        lastKnownName = null
        mso = null
        hasBeenOpen = false
        takeoverReached = false
        takeoverTimer?.cancel(); takeoverTimer = null
    }

    fun retryNow() {
        val h = host ?: return
        takeoverReached = false
        takeoverTimer?.cancel(); takeoverTimer = null
        stack.connect(h)
        startTakeoverCountdown()
    }

    fun onForeground() {
        val h = host ?: return
        if (phase !is ConnectionPhase.Open) stack.connect(h)
    }

    fun selectInput(id: String) {
        val m = mso ?: return
        if (m.currentInput == id) {
            controller.selectInput(id)
            if (id.startsWith("h")) show("HDMI re-handshake sent")
            return
        }
        controller.selectInput(id)
        switchingInputId = id
        switchingTimer?.cancel()
        switchingTimer = viewModelScope.launch {
            delay(4000)
            switchingInputId = null
        }
    }

    fun show(message: String) {
        toast = message
    }

    // ---- App-local input visibility (never writes /inputs/<id>/visible) ----

    fun isInputVisible(id: String) = id in localVisibleInputs

    fun setInputVisibleLocally(id: String, visible: Boolean) {
        localVisibleInputs = if (visible) localVisibleInputs + id else localVisibleInputs - id
        visibilityKey?.let {
            prefs.edit().putStringSet("visibleInputs.$it", localVisibleInputs).apply()
        }
    }

    private fun seedInputVisibilityIfNeeded(view: MsoView) {
        val key = view.firmware.serialNumber ?: host ?: "default"
        if (key == visibilityKey) return
        visibilityKey = key
        val stored = prefs.getStringSet("visibleInputs.$key", null)
        localVisibleInputs = stored
            ?: view.inputs.filter { it.visible }.map { it.id }.toSet().also {
                prefs.edit().putStringSet("visibleInputs.$key", it).apply()
            }
    }

    var beqBandsWarningShown: Boolean
        get() = prefs.getBoolean("beqBandsWarningShown", false)
        set(value) = prefs.edit().putBoolean("beqBandsWarningShown", value).apply()

    // ---- BEQ catalog -----------------------------------------------------

    fun beqTitle(active: String): String {
        val c = catalog ?: return "…"
        return c.lookup(active)?.displayTitle ?: active
    }

    fun beqEntry(active: String): BeqCatalogEntry? = catalog?.lookup(active)

    fun refreshCatalog() {
        if (catalogRefreshing) return
        catalogRefreshing = true
        viewModelScope.launch {
            val message = when (val r = catalogRepository.refresh()) {
                is BeqRefreshResult.Updated -> {
                    catalog = withContext(Dispatchers.Default) { catalogRepository.load() }
                    "Catalog updated (${r.entryCount} titles)"
                }
                BeqRefreshResult.NotModified -> "Catalog already up to date"
                is BeqRefreshResult.Failed -> "Update failed: ${r.reason}"
            }
            catalogRefreshing = false
            show(message)
        }
    }

    // ---- Observation -----------------------------------------------------

    private fun observe() {
        viewModelScope.launch {
            stack.client.view.collect { view ->
                mso = view
                if (view != null) {
                    seedInputVisibilityIfNeeded(view)
                    if (view.unitName != lastKnownName) {
                        lastKnownName = view.unitName
                        prefs.edit().putString("unitName", view.unitName).apply()
                    }
                    val switching = switchingInputId
                    if (switching != null && view.currentInput == switching) {
                        switchingTimer?.cancel()
                        switchingInputId = null
                    }
                }
            }
        }
        viewModelScope.launch {
            stack.client.connection.collect { p ->
                phase = p
                if (p is ConnectionPhase.Open) {
                    hasBeenOpen = true
                    takeoverReached = false
                    bannerVisible = false
                    takeoverTimer?.cancel(); takeoverTimer = null
                } else if (p !is ConnectionPhase.Idle && mso != null) {
                    bannerVisible = hasBeenOpen
                    if (!takeoverReached && takeoverTimer == null) startTakeoverCountdown()
                }
            }
        }
        viewModelScope.launch {
            uiNetworkMonitor.available.collect { available ->
                val was = networkAvailable
                networkAvailable = available
                if (!was && available) {
                    host?.let {
                        takeoverReached = false
                        takeoverTimer?.cancel(); takeoverTimer = null
                        stack.connect(it)
                    }
                }
            }
        }
        viewModelScope.launch {
            stack.client.events.collect { /* log-only surface */ }
        }
    }

    private fun startTakeoverCountdown() {
        takeoverTimer?.cancel()
        takeoverTimer = viewModelScope.launch {
            delay(5000)
            if (phase !is ConnectionPhase.Open) takeoverReached = true
            takeoverTimer = null
        }
    }
}

package gr.erevos.calendar

import android.app.Application
import gr.erevos.calendar.data.Prefs
import gr.erevos.calendar.data.Repo
import gr.erevos.calendar.data.SqliteRecDb
import gr.erevos.calendar.data.Store
import gr.erevos.calendar.reminders.Notifs
import gr.erevos.calendar.reminders.Reminders
import gr.erevos.calendar.sync.Family
import gr.erevos.calendar.sync.RelayJob
import gr.erevos.calendar.sync.SyncManager
import gr.erevos.calendar.sync.SyncService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/** Process-wide singletons. */
object Graph {
    lateinit var app: Application
    lateinit var prefs: Prefs
    lateinit var store: Store
    lateinit var repo: Repo
    lateinit var sync: SyncManager
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun joinFamily(f: Family) {
        prefs.setFamily(f)
        sync.restart()
        RelayJob.schedule(app, prefs.relayOn.value)
    }

    fun setRemoteSync(on: Boolean) {
        prefs.setRelayOn(on)
        sync.restart()
        RelayJob.schedule(app, on && prefs.family.value != null)
    }

    fun setRelayServer(url: String) {
        prefs.setRelayUrl(url)
        sync.restart()
    }

    /** Leaves the family and erases every family record from this device. */
    fun leaveFamily() {
        SyncService.setEnabled(app, false)
        RelayJob.schedule(app, false)
        store.wipe()
        prefs.clearAll()
        sync.restart()
        Reminders.reschedule(app)
    }
}

class ErevosApp : Application() {
    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        Graph.app = this
        Graph.prefs = Prefs(this)
        Graph.store = Store(SqliteRecDb(this)) { Graph.prefs.deviceId }
        Graph.repo = Repo(Graph.store, Graph.prefs, Graph.scope)
        Graph.sync = SyncManager(this, Graph.store, Graph.prefs)
        Notifs.createChannels(this)
        RelayJob.schedule(this, Graph.prefs.relayOn.value && Graph.prefs.family.value != null)
        Graph.scope.launch {
            Graph.store.recs.debounce(1500).collect {
                try {
                    Reminders.reschedule(this@ErevosApp)
                } catch (e: Exception) {
                    // never crash the app because of an alarm
                }
            }
        }
    }
}

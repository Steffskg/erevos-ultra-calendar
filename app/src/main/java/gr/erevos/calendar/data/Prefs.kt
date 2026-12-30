package gr.erevos.calendar.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import gr.erevos.calendar.sync.Family
import gr.erevos.calendar.sync.RelayState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Base64
import java.util.UUID

/** Device-local settings. Never synced. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("erevos", Context.MODE_PRIVATE)

    var deviceId: String = sp.getString("deviceId", null) ?: newDeviceId()
        private set

    private val _family = MutableStateFlow(loadFamily())
    val family: StateFlow<Family?> get() = _family

    private val _meId = MutableStateFlow(sp.getString("meId", null))
    val meId: StateFlow<String?> get() = _meId

    /** 0 = dark (Erevos), 1 = light, 2 = follow system */
    private val _theme = MutableStateFlow(sp.getInt("theme", 0))
    val theme: StateFlow<Int> get() = _theme

    private val _bgSync = MutableStateFlow(sp.getBoolean("bgSync", false))
    val bgSync: StateFlow<Boolean> get() = _bgSync

    private val _deviceName = MutableStateFlow(sp.getString("deviceName", null) ?: defaultName())
    val deviceName: StateFlow<String> get() = _deviceName

    /** Remote sync through the public relay (end-to-end encrypted). */
    private val _relayOn = MutableStateFlow(sp.getBoolean("relayOn", true))
    val relayOn: StateFlow<Boolean> get() = _relayOn

    private val _relayUrl = MutableStateFlow(sp.getString("relayUrl", null) ?: DEFAULT_RELAY)
    val relayUrl: StateFlow<String> get() = _relayUrl

    val relayState: RelayState = object : RelayState {
        override val enabled: Boolean get() = _relayOn.value
        override val url: String get() = _relayUrl.value
        override var cursorTime: Long
            get() = sp.getLong("relayCursor", 0L)
            set(v) {
                sp.edit().putLong("relayCursor", v).apply()
            }
        override var pubSeq: Long
            get() = sp.getLong("relayPubSeq", 0L)
            set(v) {
                sp.edit().putLong("relayPubSeq", v).apply()
            }
    }

    fun setRelayOn(on: Boolean) {
        sp.edit().putBoolean("relayOn", on).apply()
        _relayOn.value = on
    }

    fun setRelayUrl(u: String) {
        val v = u.trim().trimEnd('/').ifBlank { DEFAULT_RELAY }
        sp.edit().putString("relayUrl", v).putLong("relayCursor", 0L).apply()
        _relayUrl.value = v
    }

    private fun newDeviceId(): String {
        val id = UUID.randomUUID().toString()
        sp.edit().putString("deviceId", id).apply()
        return id
    }

    private fun defaultName(): String {
        val m = Build.MODEL
        return if (m.isNullOrBlank()) "Android" else m
    }

    private fun loadFamily(): Family? {
        val id = sp.getString("famId", null) ?: return null
        val key = sp.getString("famKey", null) ?: return null
        val name = sp.getString("famName", null) ?: ""
        return try {
            Family(id, name, Base64.getDecoder().decode(key))
        } catch (e: Exception) {
            null
        }
    }

    fun setFamily(f: Family) {
        sp.edit()
            .putString("famId", f.id)
            .putString("famName", f.name)
            .putString("famKey", Base64.getEncoder().encodeToString(f.key))
            .apply()
        _family.value = f
    }

    fun setMe(id: String?) {
        sp.edit().putString("meId", id).apply()
        _meId.value = id
    }

    fun setTheme(t: Int) {
        sp.edit().putInt("theme", t).apply()
        _theme.value = t
    }

    fun setBgSync(on: Boolean) {
        sp.edit().putBoolean("bgSync", on).apply()
        _bgSync.value = on
    }

    fun setDeviceName(n: String) {
        val v = n.trim().ifBlank { defaultName() }
        sp.edit().putString("deviceName", v).apply()
        _deviceName.value = v
    }

    fun watermark(peer: String): Long = sp.getLong("wm_$peer", 0L)

    fun setWatermark(peer: String, v: Long) {
        sp.edit().putLong("wm_$peer", v).apply()
    }

    fun manualHosts(): MutableSet<String> = HashSet(sp.getStringSet("manualHosts", emptySet()) ?: emptySet())

    fun addManualHost(h: String) {
        val s = manualHosts()
        s.add(h)
        sp.edit().putStringSet("manualHosts", s).apply()
    }

    fun removeManualHost(h: String) {
        val s = manualHosts()
        s.remove(h)
        sp.edit().putStringSet("manualHosts", s).apply()
    }

    var lastReminderCheck: Long
        get() = sp.getLong("remLast", 0L)
        set(v) {
            sp.edit().putLong("remLast", v).apply()
        }

    var askedNotifications: Boolean
        get() = sp.getBoolean("askedNotif", false)
        set(v) {
            sp.edit().putBoolean("askedNotif", v).apply()
        }

    /**
     * Leaves the family: forgets the key and every per-device setting except the theme.
     * A fresh device id is generated so this device looks brand new to other devices.
     */
    fun clearAll() {
        val theme = _theme.value
        sp.edit().clear().putInt("theme", theme).apply()
        deviceId = newDeviceId()
        _family.value = null
        _meId.value = null
        _bgSync.value = false
        _deviceName.value = defaultName()
        _relayOn.value = true
        _relayUrl.value = DEFAULT_RELAY
    }

    companion object {
        const val DEFAULT_RELAY = "https://ntfy.sh"
    }
}

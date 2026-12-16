package app.axon.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.BatteryState
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.InputDevice
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** A connected accessory with a known battery level (0-100). */
data class DeviceBattery(val kind: Kind, val name: String, val level: Int, val charging: Boolean) {
    enum class Kind { REMOTE, GAMEPAD, HEADPHONES }
}

/**
 * Battery levels for the footer: the remote and gamepads (InputDevice battery, no permission needed) and
 * Bluetooth headphones and speakers (needs the Nearby devices permission). Only active between [start] and
 * [stop] while the launcher is visible; listens for changes and re-reads once a minute.
 */
class DeviceBatteries(context: Context, onChange: (List<DeviceBattery>) -> Unit) {
    /* Cleared in release(): Bluetooth may call back after the activity is gone, and must not keep it. */
    @Volatile private var onChange: ((List<DeviceBattery>) -> Unit)? = onChange
    private val handler = Handler(Looper.getMainLooper())
    /* Only the application context: Bluetooth keeps listeners and their context alive, and an activity kept that way
       would stay in memory after it is recreated. */
    private val app: Context = context.applicationContext
    private val input = app.getSystemService(InputManager::class.java)
    private val bluetooth = app.getSystemService(BluetoothManager::class.java)?.adapter
    /** Battery levels announced by the Bluetooth stack, by device address. */
    private val announced = ConcurrentHashMap<String, Int>()
    private var running = false
    private var last: List<DeviceBattery> = emptyList()

    private val tick = object : Runnable {
        override fun run() { publish(); handler.postDelayed(this, 60_000L) }
    }

    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = publish()
        override fun onInputDeviceRemoved(deviceId: Int) = publish()
        override fun onInputDeviceChanged(deviceId: Int) = publish()
    }

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action == ACTION_BATTERY_LEVEL_CHANGED) {
                @Suppress("DEPRECATION") val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                if (device != null) { if (level in 0..100) announced[device.address] = level else announced.remove(device.address) }
            }
            publish()
        }
    }

    private val profilesConnected: () -> Unit = { handler.post { publish() } }

    fun start() {
        if (running) return
        running = true
        input?.registerInputDeviceListener(inputListener, handler)
        if (canUseBluetooth()) {
            val filter = IntentFilter().apply {
                addAction(ACTION_BATTERY_LEVEL_CHANGED)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
            ContextCompat.registerReceiver(app, btReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            AudioProfiles.listener = profilesConnected
            AudioProfiles.request(app, bluetooth)
        }
        handler.post(tick)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        input?.unregisterInputDeviceListener(inputListener)
        runCatching { app.unregisterReceiver(btReceiver) }
        if (AudioProfiles.listener === profilesConnected) AudioProfiles.listener = null
    }

    /** The activity is gone: stop and forget its callback. */
    fun release() {
        stop()
        onChange = null
    }

    private fun canUseBluetooth(): Boolean =
        bluetooth != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)

    private fun publish() {
        if (!running) return
        val fromInput = inputBatteries()
        val fromBluetooth = peripheralBatteries().filter { bt -> fromInput.none { it.kind == bt.kind && it.name == bt.name } }
        val list = fromInput + fromBluetooth + audioBatteries()
        if (list != last) { last = list; onChange?.invoke(list) }
    }

    /** Remote and gamepads: external input devices that report a battery. */
    private fun inputBatteries(): List<DeviceBattery> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
        return InputDevice.getDeviceIds().toList().mapNotNull { id ->
            val d = InputDevice.getDevice(id) ?: return@mapNotNull null
            if (!d.isExternal || IGNORED_INPUTS.any { d.name.contains(it, ignoreCase = true) }) return@mapNotNull null
            val state = d.batteryState
            // Bluetooth remotes report -0.01 (unknown) here; their level is read via Bluetooth below.
            if (!state.isPresent || state.capacity.isNaN() || state.capacity < 0f) return@mapNotNull null
            val gamepad = d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD &&
                d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
            DeviceBattery(
                kind = if (gamepad) DeviceBattery.Kind.GAMEPAD else DeviceBattery.Kind.REMOTE,
                name = d.name,
                level = (state.capacity * 100).roundToInt().coerceIn(0, 100),
                charging = state.status == BatteryState.STATUS_CHARGING,
            )
        }.distinctBy { it.name }
    }

    /** Paired Bluetooth peripherals (remote, gamepads) with a level from the Bluetooth stack. The Google TV remote's level is only available here. */
    @SuppressLint("MissingPermission") // checked in canUseBluetooth()
    private fun peripheralBatteries(): List<DeviceBattery> {
        if (!canUseBluetooth()) return emptyList()
        val bonded = runCatching { bluetooth?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        return bonded.mapNotNull { device ->
            val cls = runCatching { device.bluetoothClass }.getOrNull() ?: return@mapNotNull null
            if (cls.majorDeviceClass != BluetoothClass.Device.Major.PERIPHERAL) return@mapNotNull null
            val level = reportedLevel(device) ?: announced[device.address]
            if (level == null) { readBatteryService(device); return@mapNotNull null }
            val gamepad = cls.deviceClass == BluetoothClass.Device.PERIPHERAL_NON_KEYBOARD_NON_POINTING + 0x08 || // gamepad
                cls.deviceClass == BluetoothClass.Device.PERIPHERAL_NON_KEYBOARD_NON_POINTING + 0x04             // joystick
            DeviceBattery(
                kind = if (gamepad) DeviceBattery.Kind.GAMEPAD else DeviceBattery.Kind.REMOTE,
                name = runCatching { device.name }.getOrNull() ?: app.getString(R.string.remote),
                level = level,
                charging = false,
            )
        }
    }

    /** Connected Bluetooth headphones and speakers with a known battery level. */
    @SuppressLint("MissingPermission") // checked in canUseBluetooth()
    private fun audioBatteries(): List<DeviceBattery> {
        if (!canUseBluetooth()) return emptyList()
        val devices = AudioProfiles.proxies.values.flatMap { proxy -> runCatching { proxy.connectedDevices }.getOrDefault(emptyList()) }
        return devices.distinctBy { it.address }.mapNotNull { device ->
            val level = reportedLevel(device) ?: announced[device.address] ?: return@mapNotNull null
            // Connected via A2DP / headset / LE audio, so treat it as audio whatever class it reports.
            DeviceBattery(DeviceBattery.Kind.HEADPHONES, runCatching { device.name }.getOrNull() ?: app.getString(R.string.headphones), level, charging = false)
        }
    }

    /** The level the Bluetooth stack has for [device], or null if Android doesn't expose it. */
    private fun reportedLevel(device: BluetoothDevice): Int? = try {
        (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as? Int)?.takeIf { it in 0..100 }
    } catch (e: Throwable) {
        if (!loggedReflection) { loggedReflection = true; Log.i(Axon.TAG, "Bluetooth battery level not available directly; using broadcasts") }
        null
    }

    private var loggedReflection = false

    private val gattBusy = ConcurrentHashMap<String, Boolean>()
    private val gattReadAt = ConcurrentHashMap<String, Long>()

    /**
     * Reads the GATT Battery Service (0x180F / 0x2A19) over a short extra connection, since Android doesn't
     * expose the Google TV remote's level otherwise. Doesn't affect the remote's input link. At most once every
     * 10 minutes per device, only while the launcher is visible.
     */
    @SuppressLint("MissingPermission") // checked in canUseBluetooth()
    private fun readBatteryService(device: BluetoothDevice) {
        val address = device.address
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - (gattReadAt[address] ?: Long.MIN_VALUE / 2) < 10 * 60_000L) return
        if (gattBusy.putIfAbsent(address, true) != null) return
        gattReadAt[address] = now
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        var gatt: android.bluetooth.BluetoothGatt? = null
        fun finish(g: android.bluetooth.BluetoothGatt?, level: Int?) {
            if (!done.compareAndSet(false, true)) return
            runCatching { g?.disconnect() }
            runCatching { g?.close() }
            gattBusy.remove(address)
            if (level != null && level in 0..100) { announced[address] = level; handler.post { publish() } }
        }
        val callback = object : android.bluetooth.BluetoothGattCallback() {
            override fun onConnectionStateChange(g: android.bluetooth.BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) { if (!g.discoverServices()) finish(g, null) }
                else if (newState == BluetoothProfile.STATE_DISCONNECTED) finish(g, null)
            }
            override fun onServicesDiscovered(g: android.bluetooth.BluetoothGatt, status: Int) {
                val level = g.getService(BATTERY_SERVICE)?.getCharacteristic(BATTERY_LEVEL)
                if (level == null || !g.readCharacteristic(level)) finish(g, null)
            }
            override fun onCharacteristicRead(
                g: android.bluetooth.BluetoothGatt,
                characteristic: android.bluetooth.BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int,
            ) = finish(g, value.firstOrNull()?.toInt()?.and(0xFF)?.takeIf { status == android.bluetooth.BluetoothGatt.GATT_SUCCESS })
            @Deprecated("Android 12 and older")
            @Suppress("DEPRECATION")
            override fun onCharacteristicRead(
                g: android.bluetooth.BluetoothGatt,
                characteristic: android.bluetooth.BluetoothGattCharacteristic,
                status: Int,
            ) = finish(g, characteristic.value?.firstOrNull()?.toInt()?.and(0xFF)?.takeIf { status == android.bluetooth.BluetoothGatt.GATT_SUCCESS })
        }
        gatt = runCatching { device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE) }.getOrNull()
        if (gatt == null) { finish(null, null); return }
        handler.postDelayed({ finish(gatt, null) }, 15_000L) // never keep the extra connection open
    }

    companion object {
        /** Broadcast when a device reports a new battery level (needs BLUETOOTH_CONNECT). */
        const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
        private val BATTERY_SERVICE: java.util.UUID = java.util.UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        private val BATTERY_LEVEL: java.util.UUID = java.util.UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
        /** Built-in virtual input devices of the Streamer that report a fake battery. */
        private val IGNORED_INPUTS = listOf("virtual", "hdmi", "woble", "gpio", "uinput")
    }
}

/**
 * Proxies for the Bluetooth audio profiles, requested once per process. A proxy that never connects (LE audio on a
 * TV without it) can't be closed, so asking again on every start would pile up registrations.
 */
private object AudioProfiles {
    val proxies = ConcurrentHashMap<Int, BluetoothProfile>()
    @Volatile var listener: (() -> Unit)? = null
    private val requested = java.util.concurrent.atomic.AtomicBoolean(false)

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) { proxies[profile] = proxy; listener?.invoke() }
        override fun onServiceDisconnected(profile: Int) { proxies.remove(profile) }
    }

    fun request(app: Context, bluetooth: android.bluetooth.BluetoothAdapter?) {
        if (bluetooth == null || !requested.compareAndSet(false, true)) return
        for (profile in AUDIO_PROFILES) runCatching { bluetooth.getProfileProxy(app, serviceListener, profile) }
    }

    private val AUDIO_PROFILES = listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET, 22 /* LE_AUDIO */)
}

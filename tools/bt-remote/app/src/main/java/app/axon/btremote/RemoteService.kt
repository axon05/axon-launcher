package app.axon.btremote

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Executors

/**
 * Turns the phone into a Bluetooth remote (HID device profile, subclass remote control) for testing a TV.
 * Controlled over adb, see README.md:
 *   adb shell am start-foreground-service -n app.axon.btremote/.RemoteService --es cmd <command> [extras]
 * Everything it does is logged under the tag BtRemote.
 */
@SuppressLint("MissingPermission")
class RemoteService : Service() {
    private val adapter: BluetoothAdapter by lazy { getSystemService(BluetoothManager::class.java).adapter }
    private val main = Executors.newSingleThreadExecutor()
    private val keys = Executors.newSingleThreadExecutor()
    private var hid: BluetoothHidDevice? = null
    private var registered = false
    private var host: BluetoothDevice? = null
    private var pending: (() -> Unit)? = null

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            this@RemoteService.registered = registered
            log("registered=$registered plugged=${pluggedDevice?.address}")
            if (registered) pending?.invoke().also { pending = null }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            log("connection ${device.address} ${device.name}: ${stateName(state)}")
            if (state == BluetoothProfile.STATE_CONNECTED) host = device
            if (state == BluetoothProfile.STATE_DISCONNECTED && host == device) host = null
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            hid?.replyReport(device, type, id, ByteArray(2))
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }

        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) = log("protocol $protocol")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("remote", "Remote", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "remote").setContentTitle("Axon BT Remote")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        adapter.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                log("HID device profile ready")
                register()
            }

            override fun onServiceDisconnected(profile: Int) {
                hid = null; registered = false
            }
        }, BluetoothProfile.HID_DEVICE)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val cmd = intent?.getStringExtra("cmd") ?: "status"
        val addr = intent?.getStringExtra("addr")
        when (cmd) {
            "status" -> log("adapter=${adapter.address ?: "?"} name=${adapter.name} registered=$registered host=${host?.address} bonded=" +
                adapter.bondedDevices.joinToString { "${it.address}/${it.name}" })
            "pair" -> device(addr)?.let { log("createBond ${it.address}: ${it.createBond()}") }
            "connect" -> device(addr)?.let { d -> whenRegistered { log("connect ${d.address}: ${hid?.connect(d)}") } }
            "disconnect" -> host?.let { log("disconnect: ${hid?.disconnect(it)}") }
            "unpair" -> device(addr)?.let { d ->
                // removeBond is hidden; reflection works for an app's own bonds on current Android versions.
                val ok = runCatching { d.javaClass.getMethod("removeBond").invoke(d) as Boolean }.getOrElse { false }
                log("removeBond ${d.address}: $ok")
            }
            "name" -> intent?.getStringExtra("name")?.let { log("setName $it: ${adapter.setName(it)}") }
            "keys" -> {
                val seq = intent?.getStringExtra("keys").orEmpty()
                val gap = intent?.getIntExtra("gap", 450) ?: 450
                keys.execute { press(seq, gap.toLong()) }
            }
            "stop" -> {
                hid?.unregisterApp(); stopSelf()
            }
            else -> log("unknown command $cmd")
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        hid?.let { it.unregisterApp(); adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        super.onDestroy()
    }

    private fun register() {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Axon Test Remote", "Remote for testing Axon Launcher", "Axon",
            BluetoothHidDevice.SUBCLASS2_REMOTE_CONTROL, DESCRIPTOR,
        )
        log("registerApp: ${hid?.registerApp(sdp, null, null, main, callback)}")
    }

    private fun whenRegistered(action: () -> Unit) {
        if (registered) action() else pending = action
    }

    private fun device(addr: String?): BluetoothDevice? =
        if (addr == null || !BluetoothAdapter.checkBluetoothAddress(addr.uppercase())) null.also { log("need --es addr AA:BB:CC:DD:EE:FF") }
        else adapter.getRemoteDevice(addr.uppercase())

    /** Presses each key of [seq]; [gap] ms between presses. Logs when each press was sent (uptime ms). */
    private fun press(seq: String, gap: Long) {
        val d = host ?: return log("not connected, dropped: $seq")
        val hid = hid ?: return
        for (k in seq) {
            val bit = BUTTONS[k]
            if (bit == null) {
                if (k != ' ') log("unknown key $k")
                continue
            }
            val t = SystemClock.uptimeMillis()
            val mask = 1 shl bit
            hid.sendReport(d, REPORT_ID, byteArrayOf(mask.toByte(), (mask shr 8).toByte()))
            SystemClock.sleep(if (k == 'H') 800 else 100)
            hid.sendReport(d, REPORT_ID, ByteArray(2))
            log("pressed $k at $t")
            SystemClock.sleep(gap)
        }
        log("sent $seq")
    }

    private fun log(m: String) {
        Log.i(TAG, m)
    }

    private fun stateName(s: Int) = when (s) {
        BluetoothProfile.STATE_CONNECTED -> "connected"
        BluetoothProfile.STATE_CONNECTING -> "connecting"
        BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
        else -> "disconnected"
    }

    companion object {
        const val TAG = "BtRemote"
        const val REPORT_ID = 1

        /**
         * Bit in the report: C OK, U D L R arrows, B back, M home, P play/pause, + volume up, - volume down,
         * X mute, N menu; H is OK held 800 ms.
         */
        val BUTTONS = mapOf(
            'C' to 0, 'H' to 0, 'U' to 1, 'D' to 2, 'L' to 3, 'R' to 4, 'B' to 5, 'M' to 6, 'P' to 7,
            '+' to 8, '-' to 9, 'X' to 10, 'N' to 11,
        )

        /**
         * One consumer-control report like a TV remote's: menu pick (OK, KEY_SELECT), menu up/down/left/right
         * (KEY_UP/DOWN/LEFT/RIGHT), back, home, play/pause, volume up/down, mute, menu. No keyboard keys.
         */
        val DESCRIPTOR = intArrayOf(
            0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, REPORT_ID,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x0C,
            0x09, 0x41, 0x09, 0x42, 0x09, 0x43, 0x09, 0x44, 0x09, 0x45,
            0x0A, 0x24, 0x02, 0x0A, 0x23, 0x02, 0x09, 0xCD, 0x09, 0xE9, 0x09, 0xEA, 0x09, 0xE2, 0x09, 0x40,
            0x81, 0x02,
            0x95, 0x04, 0x81, 0x01, // padding to 16 bits
            0xC0,
        ).map { it.toByte() }.toByteArray()
    }
}

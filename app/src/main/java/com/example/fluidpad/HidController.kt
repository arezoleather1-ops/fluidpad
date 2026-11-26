package com.example.fluidpad

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import java.util.concurrent.Executors

/** Makes the phone look like a Bluetooth mouse + keyboard (HID device profile, Android 9+). */
@SuppressLint("MissingPermission")
class HidController(private val context: Context, private val onStatus: (String) -> Unit) {

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var hid: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null
    private var ctrlHeld = false
    private val executor = Executors.newSingleThreadExecutor()

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            onStatus(if (registered) "Ready. Pair from your computer or tap Connect." else "Not registered")
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> { host = device; onStatus("Connected: ${device.name}") }
                BluetoothProfile.STATE_DISCONNECTED -> if (device == host) { host = null; onStatus("Disconnected") }
            }
        }
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            val h = proxy as BluetoothHidDevice
            hid = h
            val sdp = BluetoothHidDeviceAppSdpSettings(
                "FluidPad", "Phone trackpad", "FluidPad",
                BluetoothHidDevice.SUBCLASS1_COMBO, DESCRIPTOR
            )
            h.registerApp(sdp, null, null, executor, callback)
        }
        override fun onServiceDisconnected(profile: Int) { hid = null }
    }

    fun start() {
        if (adapter == null || !adapter.isEnabled) { onStatus("Turn Bluetooth on"); return }
        adapter.getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE)
    }

    fun stop() {
        releaseCtrl()
        hid?.unregisterApp()
        adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
        hid = null
    }

    fun bondedDevices(): List<BluetoothDevice> = adapter?.bondedDevices?.toList() ?: emptyList()

    fun connect(device: BluetoothDevice) { hid?.connect(device) }

    private fun b(v: Int) = v.coerceIn(-127, 127).toByte()

    /** buttons: bit0 left, bit1 right, bit2 middle. wheel > 0 scrolls up. */
    fun sendMouse(buttons: Int, dx: Int, dy: Int, wheel: Int) {
        val h = host ?: return
        hid?.sendReport(h, 1, byteArrayOf(buttons.toByte(), b(dx), b(dy), b(wheel)))
    }

    fun click(button: Int) {
        sendMouse(button, 0, 0, 0)
        sendMouse(0, 0, 0, 0)
    }

    private fun sendKeys(modifiers: Int) {
        val h = host ?: return
        hid?.sendReport(h, 2, byteArrayOf(modifiers.toByte(), 0, 0, 0, 0, 0, 0, 0))
    }

    fun holdCtrl() { if (!ctrlHeld) { sendKeys(0x01); ctrlHeld = true } }
    fun releaseCtrl() { if (ctrlHeld) { sendKeys(0x00); ctrlHeld = false } }

    companion object {
        private fun u(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

        // Report ID 1 = mouse (3 buttons, X, Y, wheel). Report ID 2 = keyboard (modifiers + 6 keys).
        val DESCRIPTOR = u(
            0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x01, 0x09, 0x01, 0xA1, 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x05, 0x81, 0x03,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
            0xC0, 0xC0,
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x02, 0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x08, 0x81, 0x03,
            0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
            0xC0
        )
    }
}

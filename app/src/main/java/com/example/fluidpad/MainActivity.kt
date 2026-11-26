package com.example.fluidpad

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.*

class MainActivity : Activity() {
    private lateinit var hid: HidController
    private lateinit var status: TextView
    private var zoomPc = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        status = TextView(this).apply { text = "Starting..."; setTextColor(Color.WHITE); setPadding(24, 8, 24, 8) }
        val fluid = FluidView(this)

        hid = HidController(this) { msg -> runOnUiThread { status.text = msg } }

        fluid.listener = object : FluidView.Listener {
            override fun onMove(dx: Int, dy: Int) = hid.sendMouse(0, dx, dy, 0)
            override fun onClick(button: Int) = hid.click(button)
            override fun onScroll(steps: Int) = hid.sendMouse(0, 0, 0, steps)
            override fun onZoom(steps: Int) {
                if (zoomPc) { hid.holdCtrl(); hid.sendMouse(0, 0, 0, steps) }
            }
            override fun onGestureEnd() = hid.releaseCtrl()
        }

        val connectBtn = Button(this).apply { text = "Connect"; setOnClickListener { pickHost() } }
        val discBtn = Button(this).apply { text = "Discoverable"; setOnClickListener { makeDiscoverable() } }
        val zoomSw = Switch(this).apply {
            text = "Zoom PC "; isChecked = true; setTextColor(Color.WHITE)
            setOnCheckedChangeListener { _, c -> zoomPc = c }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(connectBtn); addView(discBtn); addView(zoomSw)
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            addView(bar); addView(status)
            addView(fluid, LinearLayout.LayoutParams(-1, 0, 1f))
        })

        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        else hid.start()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        if (res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED) hid.start()
        else status.text = "Bluetooth permission is required"
    }

    private fun pickHost() {
        val devs = try { hid.bondedDevices() } catch (e: SecurityException) { emptyList() }
        if (devs.isEmpty()) { status.text = "No paired devices. Tap Discoverable and pair from your computer."; return }
        val names = devs.map { try { it.name ?: it.address } catch (e: SecurityException) { it.address } }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Connect to")
            .setItems(names) { _, i -> hid.connect(devs[i]) }.show()
    }

    private fun makeDiscoverable() {
        startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300))
    }

    override fun onDestroy() { hid.stop(); super.onDestroy() }
}

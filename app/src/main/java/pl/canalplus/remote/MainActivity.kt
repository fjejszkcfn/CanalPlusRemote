
package pl.canalplus.remote

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val red = Color.rgb(229, 29, 54)
    private val panel = Color.rgb(42, 45, 51)
    private val buttonColor = Color.rgb(62, 66, 74)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var adapter: BluetoothAdapter? = null
    private var hid: BluetoothHidDevice? = null
    private var target: BluetoothDevice? = null
    private var registered = false
    private var connected = false

    private lateinit var status: TextView
    private lateinit var deviceInfo: TextView

    // Raport HID: klawiatura i sterowanie multimediami
    private val descriptor = """
        05 01
        09 06
        A1 01
        85 01
        05 07
        19 E0 29 E7
        15 00 25 01 75 01 95 08
        81 02
        95 01 75 08 81 01
        95 06 75 08 15 00 25 65
        05 07 19 00 29 65 81 00
        C0
        05 0C
        09 01
        A1 01
        85 02
        15 00 26 FF 03
        19 00 2A FF 03
        75 10 95 01
        81 00
        C0
    """.trimIndent()
        .split(Regex("\\s+"))
        .map { it.toInt(16).toByte() }
        .toByteArray()

    private val hidCallback = object : BluetoothHidDevice.Callback() {

        override fun onAppStatusChanged(
            pluggedDevice: BluetoothDevice?,
            registeredNow: Boolean
        ) {
            registered = registeredNow
            if (pluggedDevice != null) target = pluggedDevice
            refreshStatus()
        }

        override fun onConnectionStateChanged(
            device: BluetoothDevice,
            state: Int
        ) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                target = device
                connected = true
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                connected = false
            }
            refreshStatus()
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {

        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = proxy as BluetoothHidDevice
                registerHid()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            hid = null
            registered = false
            connected = false
            refreshStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        adapter = (
            getSystemService(Context.BLUETOOTH_SERVICE)
                as android.bluetooth.BluetoothManager
            ).adapter

        buildUi()
        ensurePermissionThenStart()
    }

    private fun buildUi() {
        val scroll = ScrollView(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(Color.rgb(23, 25, 29))
        }

        scroll.addView(root)
        setContentView(scroll)

        val header = TextView(this).apply {
            text = "C+   CANAL+ REMOTE"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(18))
        }

        root.addView(header)

        status = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            setBackgroundColor(panel)
        }

        root.addView(status, matchWrap())

        deviceInfo = TextView(this).apply {
            text = "Dekoder: nie wybrano"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
        }

        root.addView(deviceInfo)

        addButton(root, "1. Włącz Bluetooth HID", red) {
            startHid()
        }

        addButton(root, "2. Wybierz sparowany dekoder", buttonColor) {
            choosePairedDevice()
        }

        addButton(root, "Połącz z wybranym urządzeniem", buttonColor) {
            connectSelected()
        }

        val powerRow = row(root)

        addButton(powerRow, "POWER", red, 1f) {
            sendConsumer(0x0030)
        }

        addButton(powerRow, "HOME", buttonColor, 1f) {
            sendConsumer(0x0223)
        }

        addButton(powerRow, "MENU", buttonColor, 1f) {
            sendKeyboard(0x65)
        }

        val pad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(panel)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        val padParams = matchWrap().apply {
            topMargin = dp(14)
            bottomMargin = dp(14)
        }

        root.addView(pad, padParams)

        addButton(pad, "▲", buttonColor, 1f) {
            sendKeyboard(0x52)
        }

        val middle = row(pad)

        addButton(middle, "◀", buttonColor, 1f) {
            sendKeyboard(0x50)
        }

        addButton(middle, "OK", red, 1.2f) {
            sendKeyboard(0x28)
        }

        addButton(middle, "▶", buttonColor, 1f) {
            sendKeyboard(0x4F)
        }

        addButton(pad, "▼", buttonColor, 1f) {
            sendKeyboard(0x51)
        }

        val controls = row(root)

        addButton(controls, "WSTECZ", buttonColor, 1f) {
            sendKeyboard(0x29)
        }

        addButton(controls, "VOL +", buttonColor, 1f) {
            sendConsumer(0x00E9)
        }

        addButton(controls, "VOL -", buttonColor, 1f) {
            sendConsumer(0x00EA)
        }

        val media = row(root)

        addButton(media, "CH -", buttonColor, 1f) {
            sendConsumer(0x009D)
        }

        addButton(media, "PLAY/PAUSE", buttonColor, 1f) {
            sendConsumer(0x00CD)
        }

        addButton(media, "CH +", buttonColor, 1f) {
            sendConsumer(0x009C)
        }

        addButton(root, "Wycisz", buttonColor) {
            sendConsumer(0x00E2)
        }

        val note = TextView(this).apply {
            text = "Pilot wymaga aktywnej rejestracji HID i sparowania z dekoderem. Pozostaw aplikację otwartą podczas używania."
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(dp(4), dp(14), dp(4), 0)
        }

        root.addView(note)
        refreshStatus()
    }

    private fun row(parent: LinearLayout): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            parent.addView(
                this,
                matchWrap().apply { topMargin = dp(4) }
            )
        }
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        color: Int,
        weight: Float = 0f,
        action: () -> Unit
    ) {
        val b = Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(color)
            setOnClickListener { action() }
            minHeight = dp(48)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        val params = if (weight > 0f) {
            LinearLayout.LayoutParams(0, dp(52), weight).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
        } else {
            LinearLayout.LayoutParams(-1, dp(48)).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            }
        }

        parent.addView(b, params)
    }

    private fun ensurePermissionThenStart() {
        if (
            Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT),
                41
            )
        } else {
            startHid()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        results: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, results)

        if (
            requestCode == 41 &&
            results.isNotEmpty() &&
            results[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startHid()
        } else {
            toast("Brak zgody Bluetooth. Pilot nie może się połączyć.")
        }
    }

    private fun startHid() {
        val a = adapter

        if (a == null || !a.isEnabled) {
            toast("Włącz Bluetooth w telefonie.")
            refreshStatus()
            return
        }

        if (Build.VERSION.SDK_INT < 28) {
            toast("Telefon musi obsługiwać Android 9 lub nowszy.")
            return
        }

        val ok = a.getProfileProxy(
            this,
            profileListener,
            BluetoothProfile.HID_DEVICE
        )

        if (!ok) {
            toast("Nie udało się uruchomić profilu Bluetooth HID.")
        }

        refreshStatus()
    }

    private fun registerHid() {
        val service = hid ?: return

        if (registered) return

        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Canal+ Remote",
            "Bluetooth remote control",
            "Canal+ Remote",
            0x00,
            descriptor
        )

        val accepted = service.registerApp(
            sdp,
            null,
            null,
            mainExecutor,
            hidCallback
        )

        if (!accepted) {
            toast("Telefon odrzucił rejestrację HID.")
        }

        refreshStatus()
    }

    private fun choosePairedDevice() {
        if (!hasConnectPermission()) return

        val devices = try {
            adapter?.bondedDevices?.toList() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        if (devices.isEmpty()) {
            toast("Najpierw sparuj dekoder z telefonem w ustawieniach Bluetooth.")
            return
        }

        val names = devices.map {
            (it.name ?: "Urządzenie") + "  (" + it.address + ")"
        }.toTypedArray()

        android.app.AlertDialog.Builder(this)
            .setTitle("Wybierz Canal+ Box")
            .setItems(names) { _, which ->
                target = devices[which]
                deviceInfo.text = "Wybrano: ${target?.name ?: "urządzenie"}"
                refreshStatus()
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun connectSelected() {
        if (!hasConnectPermission()) return

        val service = hid
        val device = target

        if (service == null || !registered) {
            toast("Najpierw uruchom rejestrację Bluetooth HID.")
            return
        }

        if (device == null) {
            toast("Najpierw wybierz sparowany dekoder.")
            return
        }

        try {
            service.connect(device)
            toast("Wysłano żądanie połączenia.")
        } catch (_: SecurityException) {
            toast("Brak uprawnienia Bluetooth.")
        }
    }

    private fun sendKeyboard(key: Int) {
        val d = target
        val service = hid

        if (!connected || d == null || service == null) {
            toast("Brak połączenia z dekoderem.")
            return
        }

        try {
            service.sendReport(
                d,
                1,
                byteArrayOf(
                    0, 0, key.toByte(), 0, 0, 0, 0, 0
                )
            )

            mainHandler.postDelayed({
                try {
                    service.sendReport(d, 1, ByteArray(8))
                } catch (_: Exception) {
                }
            }, 70)

        } catch (_: SecurityException) {
            toast("Brak uprawnienia Bluetooth.")
        }
    }

    private fun sendConsumer(usage: Int) {
        val d = target
        val service = hid

        if (!connected || d == null || service == null) {
            toast("Brak połączenia z dekoderem.")
            return
        }

        try {
            service.sendReport(
                d,
                2,
                byteArrayOf(
                    (usage and 0xFF).toByte(),
                    ((usage shr 8) and 0xFF).toByte()
                )
            )

            mainHandler.postDelayed({
                try {
                    service.sendReport(d, 2, byteArrayOf(0, 0))
                } catch (_: Exception) {
                }
            }, 100)

        } catch (_: SecurityException) {
            toast("Brak uprawnienia Bluetooth.")
        }
    }

    private fun hasConnectPermission(): Boolean {
        if (
            Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT),
                41
            )
            return false
        }

        return true
    }

    private fun refreshStatus() {
        if (!::status.isInitialized) return

        val bt = adapter?.isEnabled == true

        status.text = when {
            !bt -> "Bluetooth telefonu: wyłączony"
            !registered -> "Bluetooth: włączony – HID: rejestracja oczekuje"
            connected -> "Bluetooth HID: połączono z dekoderem"
            else -> "Bluetooth HID: aktywny – oczekiwanie na połączenie"
        }

        if (::deviceInfo.isInitialized && target != null) {
            deviceInfo.text = "Urządzenie: ${target?.name ?: "sparowane"}"
        }
    }

    private fun matchWrap() =
        LinearLayout.LayoutParams(-1, -2)

    private fun dp(v: Int) =
        (v * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        super.onDestroy()

        try {
            hid?.unregisterApp()
        } catch (_: Exception) {
        }

        try {
            adapter?.closeProfileProxy(
                BluetoothProfile.HID_DEVICE,
                hid
            )
        } catch (_: Exception) {
        }
    }
}

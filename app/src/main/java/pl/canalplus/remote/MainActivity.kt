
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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val red = Color.rgb(220, 25, 45)
    private val screenBackground = Color.rgb(17, 18, 21)
    private val panel = Color.rgb(34, 36, 41)
    private val buttonColor = Color.rgb(53, 56, 63)
    private val textColor = Color.WHITE

    private val mainHandler = Handler(Looper.getMainLooper())

    private var adapter: BluetoothAdapter? = null
    private var hid: BluetoothHidDevice? = null
    private var target: BluetoothDevice? = null
    private var registered = false
    private var connected = false

    private lateinit var status: TextView
    private lateinit var deviceInfo: TextView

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
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(12), dp(18), dp(24))
            setBackgroundColor(screenBackground)
        }

        scroll.addView(root)
        setContentView(scroll)

        val header = TextView(this).apply {
            text = "REMOTE"
            textSize = 23f
            letterSpacing = 0.18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(14))
        }
        root.addView(header, matchWrap())

        status = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = rounded(panel, 14)
        }
        root.addView(status, matchWrap())

        deviceInfo = TextView(this).apply {
            text = "Dekoder: nie wybrano"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(deviceInfo)

        val connectionRow = row(root)
        addButton(connectionRow, "HID", buttonColor, 1f) { startHid() }
        addButton(connectionRow, "WYBIERZ", buttonColor, 1f) {
            choosePairedDevice()
        }
        addButton(connectionRow, "POŁĄCZ", red, 1f) {
            connectSelected()
        }

        addSectionTitle(root, "NAWIGACJA")

        val pad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(panel, 24)
            setPadding(dp(12), dp(14), dp(12), dp(14))
        }

        root.addView(
            pad,
            matchWrap().apply {
                topMargin = dp(5)
                bottomMargin = dp(12)
            }
        )

        addRoundButton(pad, "▲", buttonColor, 0x52)

        val middle = row(pad)
        addRoundButton(middle, "◀", buttonColor, 0x50, 1f)
        addRoundButton(middle, "OK", red, 0x28, 1.15f)
        addRoundButton(middle, "▶", buttonColor, 0x4F, 1f)

        addRoundButton(pad, "▼", buttonColor, 0x51)

        val navigation = row(root)
        addButton(navigation, "WSTECZ", buttonColor, 1f) {
            sendKeyboard(0x29)
        }
        addButton(navigation, "HOME", buttonColor, 1f) {
            sendConsumer(0x0223)
        }
        addButton(navigation, "MENU", buttonColor, 1f) {
            sendKeyboard(0x65)
        }

        addSectionTitle(root, "STEROWANIE")

        val volume = row(root)
        addButton(volume, "VOL −", buttonColor, 1f) {
            sendConsumer(0x00EA)
        }
        addButton(volume, "MUTE", buttonColor, 1f) {
            sendConsumer(0x00E2)
        }
        addButton(volume, "VOL +", buttonColor, 1f) {
            sendConsumer(0x00E9)
        }

        val media = row(root)
        addButton(media, "CH −", buttonColor, 1f) {
            sendConsumer(0x009D)
        }
        addButton(media, "PLAY / PAUSE", buttonColor, 1.5f) {
            sendConsumer(0x00CD)
        }
        addButton(media, "CH +", buttonColor, 1f) {
            sendConsumer(0x009C)
        }

        addSectionTitle(root, "KLAWIATURA NUMERYCZNA")

        val numbers = GridLayout(this).apply {
            columnCount = 3
            rowCount = 4
            alignmentMode = GridLayout.ALIGN_BOUNDS
            background = rounded(panel, 20)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        root.addView(
            numbers,
            matchWrap().apply {
                topMargin = dp(4)
                bottomMargin = dp(12)
            }
        )

        val numberKeys = listOf(
            "1" to 0x1E, "2" to 0x1F, "3" to 0x20,
            "4" to 0x21, "5" to 0x22, "6" to 0x23,
            "7" to 0x24, "8" to 0x25, "9" to 0x26,
            "" to 0, "0" to 0x27, "⌫" to 0x2A
        )

        numberKeys.forEach { (label, key) ->
            val button = TextView(this).apply {
                text = label
                textSize = 20f
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = rounded(buttonColor, 14)
                setOnClickListener {
                    if (key != 0) sendKeyboard(key)
                }
            }

            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(54)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }

            if (label.isNotEmpty()) numbers.addView(button, params)
            else numbers.addView(View(this), params)
        }

        val power = TextView(this).apply {
            text = "⏻  ZASILANIE"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(red, 18)
            
        val powerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val power = TextView(this).apply {
            text = "⏻  ZASILANIE"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(red, 18)
            setPadding(dp(8), dp(15), dp(8), dp(15))
            setOnClickListener { sendConsumer(0x0030) }
        }

        val sleep = TextView(this).apply {
            text = "☾  UŚPIJ"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(buttonColor, 18)
            setPadding(dp(8), dp(15), dp(8), dp(15))
            setOnClickListener { sendConsumer(0x0032) }
        }

        powerRow.addView(power, LinearLayout.LayoutParams(
            0, dp(54), 1f
        ).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        })

        powerRow.addView(sleep, LinearLayout.LayoutParams(
            0, dp(54), 1f
        ).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        })

        root.addView(
            powerRow,
            matchWrap().apply {
                topMargin = dp(8)
            }
        )

        val note = TextView(this).apply {
            text = "Pozostaw aplikację otwartą podczas korzystania z pilota."
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.GRAY)
            setPadding(dp(5), dp(16), dp(5), 0)
        }
        root.addView(note)


        refreshStatus()
    }

    private fun addSectionTitle(parent: LinearLayout, title: String) {
        val label = TextView(this).apply {
            text = title
            textSize = 12f
            letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.LTGRAY)
            setPadding(dp(4), dp(16), dp(4), dp(5))
        }
        parent.addView(label, matchWrap())
    }

    private fun row(parent: LinearLayout): LinearLayout {
        val result = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        parent.addView(
            result,
            matchWrap().apply { topMargin = dp(3) }
        )
        return result
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        color: Int,
        weight: Float,
        action: () -> Unit
    ) {
        val button = TextView(this).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = rounded(color, 14)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            setOnClickListener { action() }
        }

        val params = LinearLayout.LayoutParams(
            0,
            dp(48),
            weight
        ).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        }

        parent.addView(button, params)
    }

    private fun addRoundButton(
        parent: LinearLayout,
        label: String,
        color: Int,
        key: Int,
        weight: Float = 0f
    ) {
        val button = TextView(this).apply {
            text = label
            textSize = if (label == "OK") 17f else 25f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = oval(color)
            setOnClickListener { sendKeyboard(key) }
        }

        val size = if (weight > 1f) dp(68) else dp(62)

        val params = if (weight > 0f) {
            LinearLayout.LayoutParams(0, size, weight)
        } else {
            LinearLayout.LayoutParams(size, size)
        }

        params.setMargins(dp(7), dp(5), dp(7), dp(5))
        parent.addView(button, params)
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun oval(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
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
            toast("Brak zgody Bluetooth.")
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
            toast("Wymagany Android 9 lub nowszy.")
            return
        }

        val ok = a.getProfileProxy(
            this,
            profileListener,
            BluetoothProfile.HID_DEVICE
        )

        if (!ok) {
            toast("Nie udało się uruchomić Bluetooth HID.")
        }

        refreshStatus()
    }

    private fun registerHid() {
        val service = hid ?: return
        if (registered) return

        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Remote Control",
            "Bluetooth remote control",
            "Remote",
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
            toast("Najpierw sparuj dekoder w ustawieniach Bluetooth.")
            return
        }

        val names = devices.map {
            (it.name ?: "Urządzenie") + " (" + it.address + ")"
        }.toTypedArray()

        android.app.AlertDialog.Builder(this)
            .setTitle("Wybierz dekoder")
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
            toast("Najpierw uruchom HID.")
            return
        }

        if (device == null) {
            toast("Najpierw wybierz dekoder.")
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
                byteArrayOf(0, 0, key.toByte(), 0, 0, 0, 0, 0)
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
            !registered -> "Bluetooth włączony – oczekiwanie na HID"
            connected -> "Połączono z dekoderem"
            else -> "HID aktywny – oczekiwanie na połączenie"
        }

        if (::deviceInfo.isInitialized && target != null) {
            deviceInfo.text = "Urządzenie: ${target?.name ?: "sparowane"}"
        }
    }

    private fun matchWrap() =
        LinearLayout.LayoutParams(-1, -2)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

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

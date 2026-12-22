
package pl.canalplus.remote

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothManager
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
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.view.MotionEvent

class MainActivity : Activity() {

    private val red = Color.rgb(138, 180, 248)
private val screenBackground = Color.rgb(19, 20, 23)
private val panel = Color.rgb(39, 41, 46)
private val buttonColor = Color.rgb(55, 57, 63)
private val accent = Color.rgb(138, 180, 248)
private val textColor = Color.rgb(245, 246, 250)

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

    05 01
    09 02
    A1 01
    85 03
    09 01
    A1 00
    05 09
    19 01 29 03
    15 00 25 01
    95 03 75 01
    81 02
    95 01 75 05
    81 01
    05 01
    09 30 09 31
    16 01 80 26 FF 7F
    75 10 95 02
    81 06
    C0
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

        override fun onServiceConnected(
            profile: Int,
            proxy: BluetoothProfile
        ) {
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
                as BluetoothManager
            ).adapter

        buildUi()
        ensurePermissionThenStart()
    }

    private fun buildUi() {

    val scroll = ScrollView(this)

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(18), dp(8), dp(18), dp(22))
        setBackgroundColor(screenBackground)
    }

    scroll.addView(root)
    setContentView(scroll)

    // GÓRNY PASEK

    val header = TextView(this).apply {
        text = "Google TV Remote"
        textSize = 23f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setTextColor(textColor)
        setPadding(0, dp(18), 0, dp(15))
    }

    root.addView(header, matchWrap())

    status = TextView(this).apply {
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(Color.LTGRAY)
        setPadding(dp(12), dp(11), dp(12), dp(11))
        background = rounded(panel, 25)
    }

    root.addView(status, matchWrap())

    deviceInfo = TextView(this).apply {
        text = "Nie wybrano dekodera"
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(Color.GRAY)
        setPadding(0, dp(8), 0, dp(12))
    }

    root.addView(deviceInfo)

    // ZASILANIE

    val powerRow = row(root)

    addButton(powerRow, "⏻", buttonColor, 1f) {
        sendConsumer(0x0030)
    }

    addButton(powerRow, "☾", buttonColor, 1f) {
        sendConsumer(0x0032)
    }

    addButton(powerRow, "⚙", buttonColor, 1f) {
        sendKeyboard(0x65)
    }

    // PANEL NAWIGACJI

    addSectionTitle(root, "NAWIGACJA")

    val pad = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = rounded(panel, 100)
        setPadding(dp(12), dp(12), dp(12), dp(12))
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
    addRoundButton(middle, "OK", accent, 0x28, 1.15f)
    addRoundButton(middle, "▶", buttonColor, 0x4F, 1f)

    addRoundButton(pad, "▼", buttonColor, 0x51)

    // PRZYCISKI FUNKCYJNE

    val navigation = row(root)

    addButton(navigation, "↶", buttonColor, 1f) {
        sendKeyboard(0x29)
    }

    addButton(navigation, "⌂", buttonColor, 1f) {
        sendConsumer(0x0223)
    }

    addButton(navigation, "⋮", buttonColor, 1f) {
        sendKeyboard(0x65)
    }

    // ASYSTENT

    val assistant = row(root)

    addButton(assistant, "🎙  ASYSTENT", buttonColor, 1f) {
        sendKeyboard(0x65)
    }

    // GŁOŚNOŚĆ

    addSectionTitle(root, "GŁOŚNOŚĆ")

    val volume = row(root)

    addButton(volume, "−", buttonColor, 1f) {
        sendConsumer(0x00EA)
    }

    addButton(volume, "MUTE", buttonColor, 1f) {
        sendConsumer(0x00E2)
    }

    addButton(volume, "+", buttonColor, 1f) {
        sendConsumer(0x00E9)
    }


    // KANAŁY

    val channels = row(root)

    addButton(channels, "CH −", buttonColor, 1f) {
        sendConsumer(0x009D)
    }

    addButton(channels, "CH +", buttonColor, 1f) {
        sendConsumer(0x009C)
    }

    // PISANIE

    addSectionTitle(root, "KLAWIATURA")

    val textButton = TextView(this).apply {
        text = "⌨  WPISZ TEKST"
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = rounded(buttonColor, 25)
        setPadding(dp(12), dp(16), dp(12), dp(16))

        setOnClickListener {
            showTextDialog()
        }
    }

    root.addView(
        textButton,
        matchWrap().apply {
            topMargin = dp(4)
            bottomMargin = dp(12)
        }
    )

    // BLUETOOTH

    addSectionTitle(root, "POŁĄCZENIE BLUETOOTH")

    val connectionRow = row(root)

    addButton(connectionRow, "HID", buttonColor, 1f) {
        startHid()
    }

    addButton(connectionRow, "WYBIERZ", buttonColor, 1f) {
        choosePairedDevice()
    }

    addButton(connectionRow, "POŁĄCZ", accent, 1f) {
        connectSelected()
    }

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
    }

    val size = if (weight > 1f) dp(68) else dp(62)

    val params = if (weight > 0f) {
        LinearLayout.LayoutParams(0, size, weight)
    } else {
        LinearLayout.LayoutParams(size, size)
    }

    params.setMargins(dp(7), dp(5), dp(7), dp(5))
    parent.addView(button, params)

    if (label == "OK") {
        button.setOnClickListener {
            sendKeyboard(key)
        }
        return
    }

    button.setOnTouchListener { view, event ->
        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {
                view.isPressed = true

                val startTime = System.currentTimeMillis()

                val (dx, dy) = when (key) {
                    0x52 -> Pair(0, -1)
                    0x51 -> Pair(0, 1)
                    0x50 -> Pair(-1, 0)
                    0x4F -> Pair(1, 0)
                    else -> Pair(0, 0)
                }

                val repeat = object : Runnable {
                    override fun run() {
                        if (!view.isPressed) return

                        val held = System.currentTimeMillis() - startTime

                        val speed = when {
                            held < 300 -> 3
                            held < 700 -> 6
                            held < 1200 -> 10
                            else -> 18
                        }

                        sendMouseMove(dx * speed, dy * speed)

                        mainHandler.postDelayed(this, 20)
                    }
                }

                view.setTag(repeat)
                mainHandler.post(repeat)

                true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                view.isPressed = false

                (view.getTag() as? Runnable)?.let {
                    mainHandler.removeCallbacks(it)
                }

                true
            }

            else -> true
        }
    }
}

private fun addButton(
    parent: LinearLayout,
    label: String,
    color: Int,
    weight: Float = 0f,
    action: () -> Unit
) {
    val button = TextView(this).apply {
        text = label
        textSize = 22f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = rounded(color, 18)
        isFocusable = true
        isClickable = true
        setPadding(dp(10), dp(10), dp(10), dp(10))

        setOnClickListener {
            action()
        }
    }

    val params = if (weight > 0f) {
        LinearLayout.LayoutParams(0, dp(48), weight)
    } else {
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(48)
        )
    }

    params.setMargins(dp(4), dp(4), dp(4), dp(4))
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

    // OKNO WPISYWANIA TEKSTU

    private fun showTextDialog() {
        val input = EditText(this).apply {
            hint = "Wpisz tekst do dekodera"
            textSize = 17f
            setTextColor(Color.BLACK)
            setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 1
            maxLines = 4
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Wpisz tekst")
            .setView(input)
            .setPositiveButton("WYŚLIJ DO TV", null)
            .setNegativeButton("ANULUJ", null)
            .create()

        dialog.setOnShowListener {
            dialog.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            )

            input.requestFocus()

            input.postDelayed({
                val keyboard = getSystemService(
                    INPUT_METHOD_SERVICE
                ) as InputMethodManager

                keyboard.showSoftInput(
                    input,
                    InputMethodManager.SHOW_IMPLICIT
                )
            }, 200)

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    val text = input.text.toString()

                    if (text.isNotBlank()) {
                        sendText(text)
                        dialog.dismiss()
                    } else {
                        toast("Najpierw wpisz tekst.")
                    }
                }
        }

        dialog.show()
    }

    // MAPOWANIE ZNAKÓW HID

    private fun mapCharacter(char: Char): Pair<Int, Int>? {
        if (char in 'a'..'z') {
            return Pair(0, 0x04 + (char - 'a'))
        }

        if (char in 'A'..'Z') {
            return Pair(2, 0x04 + (char - 'A'))
        }

        if (char in '1'..'9') {
            return Pair(0, 0x1E + (char - '1'))
        }

        if (char == '0') return Pair(0, 0x27)
        if (char == ' ') return Pair(0, 0x2C)
        if (char == '\n') return Pair(0, 0x28)

        return when (char) {
            '!' -> Pair(2, 0x1E)
            '@' -> Pair(2, 0x1F)
            '#' -> Pair(2, 0x20)
            '$' -> Pair(2, 0x21)
            '%' -> Pair(2, 0x22)
            '^' -> Pair(2, 0x23)
            '&' -> Pair(2, 0x24)
            '*' -> Pair(2, 0x25)
            '(' -> Pair(2, 0x26)
            ')' -> Pair(2, 0x27)
            '-' -> Pair(0, 0x2D)
            '_' -> Pair(2, 0x2D)
            '=' -> Pair(0, 0x2E)
            '+' -> Pair(2, 0x2E)
            '[' -> Pair(0, 0x2F)
            '{' -> Pair(2, 0x2F)
            ']' -> Pair(0, 0x30)
            '}' -> Pair(2, 0x30)
            '\\' -> Pair(0, 0x31)
            '|' -> Pair(2, 0x31)
            ';' -> Pair(0, 0x33)
            ':' -> Pair(2, 0x33)
            '\'' -> Pair(0, 0x34)
            '"' -> Pair(2, 0x34)
            '`' -> Pair(0, 0x35)
            '~' -> Pair(2, 0x35)
            ',' -> Pair(0, 0x36)
            '<' -> Pair(2, 0x36)
            '.' -> Pair(0, 0x37)
            '>' -> Pair(2, 0x37)
            '/' -> Pair(0, 0x38)
            '?' -> Pair(2, 0x38)
            else -> null
        }
    }

    private fun sendText(text: String) {
        if (!connected || target == null || hid == null) {
            toast("Brak połączenia z dekoderem.")
            return
        }

        val characters = text.mapNotNull { mapCharacter(it) }

        if (characters.isEmpty()) {
            toast("Brak obsługiwanych znaków.")
            return
        }

        if (text.length != characters.size) {
            toast("Pominięto nieobsługiwane znaki, np. polskie litery.")
        }

        characters.forEachIndexed { index, mapped ->
            val delay = index * 140L

            mainHandler.postDelayed({
                sendKeyboardReport(mapped.first, mapped.second)

                mainHandler.postDelayed({
                    sendKeyboardReport(0, 0)
                }, 70)
            }, delay)
        }
    }

    private fun sendKeyboardReport(modifier: Int, key: Int) {
        val device = target ?: return
        val service = hid ?: return

        try {
            service.sendReport(
                device,
                1,
                byteArrayOf(
                    modifier.toByte(),
                    0,
                    key.toByte(),
                    0, 0, 0, 0, 0
                )
            )
        } catch (_: Exception) {
            toast("Błąd wysyłania klawisza.")
        }
    }

    // UPRAWNIENIA BLUETOOTH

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
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            results
        )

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

    private fun hasConnectPermission(): Boolean {
        return Build.VERSION.SDK_INT < 31 ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }

    // BLUETOOTH HID

    private fun startHid() {
        if (!hasConnectPermission()) {
            ensurePermissionThenStart()
            return
        }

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

        if (hid != null) {
            registerHid()
            refreshStatus()
            return
        }

        try {
            val ok = a.getProfileProxy(
                this,
                profileListener,
                BluetoothProfile.HID_DEVICE
            )

            if (!ok) {
                toast("Nie udało się uruchomić Bluetooth HID.")
            }
        } catch (_: SecurityException) {
            toast("Brak uprawnień Bluetooth.")
        }

        refreshStatus()
    }

    private fun registerHid() {
        val service = hid ?: return
        if (registered) return

        try {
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
        } catch (_: SecurityException) {
            
            toast("Błąd rejestracji Bluetooth HID.")
        }
    }

    private fun choosePairedDevice() {
        if (!hasConnectPermission()) {
            ensurePermissionThenStart()
            return
        }

        try {
            val devices = adapter?.bondedDevices?.toList() ?: emptyList()

            if (devices.isEmpty()) {
                toast("Brak sparowanych urządzeń Bluetooth.")
                return
            }

            val names = devices.map {
                "${it.name ?: "Nieznane urządzenie"}\n${it.address}"
            }.toTypedArray()

            AlertDialog.Builder(this)
                .setTitle("Wybierz dekoder")
                .setItems(names) { _, which ->
                    target = devices[which]
                    deviceInfo.text =
                        "Wybrano: ${target?.name ?: "urządzenie"}"
                    refreshStatus()
                }
                .setNegativeButton("ANULUJ", null)
                .show()

        } catch (_: SecurityException) {
            toast("Brak uprawnień Bluetooth.")
        }
    }

    private fun connectSelected() {
        if (!hasConnectPermission()) {
            ensurePermissionThenStart()
            return
        }

        val device = target
        val service = hid

        if (device == null) {
            toast("Najpierw wybierz dekoder.")
            return
        }

        if (service == null || !registered) {
            toast("Najpierw uruchom HID.")
            startHid()
            return
        }

        try {
            val result = service.connect(device)
            if (!result) {
                toast("Nie udało się rozpocząć połączenia.")
            }
        } catch (_: SecurityException) {
            toast("Brak uprawnień Bluetooth.")
        }

        refreshStatus()
    }

    private fun sendKeyboard(key: Int) {
        if (!connected || target == null || hid == null) {
            toast("Brak połączenia z dekoderem.")
            return
        }

        sendKeyboardReport(0, key)

        mainHandler.postDelayed({
            sendKeyboardReport(0, 0)
        }, 100)
    }

private fun sendMouseMove(dx: Int, dy: Int) {
    val device = target ?: return
    val service = hid ?: return

    if (!connected) return

    try {
        val x = dx.toShort()
        val y = dy.toShort()

        service.sendReport(
            device,
            3,
            byteArrayOf(
                0,
                x.toByte(),
                (x.toInt() shr 8).toByte(),
                y.toByte(),
                (y.toInt() shr 8).toByte()
            )
        )
    } catch (_: Exception) {
        // Ignorujemy pojedyncze błędy ruchu myszy
    }
}

    private fun sendConsumer(usage: Int) {
        val device = target
        val service = hid

        if (!connected || device == null || service == null) {
            toast("Brak połączenia z dekoderem.")
            return
        }

        try {
            val report = byteArrayOf(
                (usage and 0xFF).toByte(),
                ((usage shr 8) and 0xFF).toByte()
            )

            service.sendReport(device, 2, report)

            mainHandler.postDelayed({
                try {
                    service.sendReport(
                        device,
                        2,
                        byteArrayOf(0, 0)
                    )
                } catch (_: Exception) {
                    // Urządzenie mogło się rozłączyć.
                }
            }, 100)

        } catch (_: SecurityException) {
            toast("Brak uprawnień Bluetooth.")
        } catch (_: Exception) {
            toast("Nie udało się wysłać polecenia.")
        }
    }

    private fun refreshStatus() {
        if (!::status.isInitialized) return

        status.text = when {
            connected -> "● POŁĄCZONO Z DEKODEREM"
            registered -> "● HID GOTOWY – OCZEKIWANIE NA DEKODER"
            hid != null -> "HID URUCHOMIONY"
            else -> "BLUETOOTH HID NIEAKTYWNY"
        }

        status.setTextColor(
            if (connected) Color.GREEN else Color.LTGRAY
        )

        if (::deviceInfo.isInitialized && target != null) {
            deviceInfo.text =
                "Dekoder: ${target?.name ?: "urządzenie"}"
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun matchWrap(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)

        try {
            hid?.unregisterApp()
            adapter?.let {
                if (hid != null) {
                    it.closeProfileProxy(
                        BluetoothProfile.HID_DEVICE,
                        hid
                    )
                }
            }
        } catch (_: Exception) {
            // Zabezpieczenie przy zamykaniu aplikacji.
        }

        hid = null
        super.onDestroy()
    }
}

         

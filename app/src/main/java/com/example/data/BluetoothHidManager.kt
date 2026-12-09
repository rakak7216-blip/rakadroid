package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class BluetoothHidManager(private val context: Context) {

    private val _state = MutableStateFlow(
        BluetoothHidUiState(
            isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
            statusDetail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                "Tap 'Enable Bluetooth HID' to pair/connect as a wireless Keyboard & Mouse"
            } else {
                "Bluetooth HID Device profile requires Android 9 (API 28) or newer"
            },
        ),
    )
    val state: StateFlow<BluetoothHidUiState> = _state.asStateFlow()

    private var hidDeviceProxy: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    fun hasBluetoothConnectPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun refreshSnapshot() {
        try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter? = btManager?.adapter
            val hasPerm = hasBluetoothConnectPermission()
            val enabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
            val paired = if (adapter != null && enabled && hasPerm) {
                runCatching {
                    adapter.bondedDevices.orEmpty().map { dev ->
                        PairedBtHost(
                            name = dev.name?.takeIf { it.isNotBlank() } ?: "Paired Host",
                            address = dev.address ?: "00:00:00:00:00:00",
                        )
                    }.sortedBy { it.name.lowercase() }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            _state.update { current ->
                current.copy(
                    isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
                    hasPermission = hasPerm,
                    isBluetoothEnabled = enabled,
                    pairedHosts = paired,
                )
            }
        } catch (_: Throwable) {
            _state.update { it.copy(statusDetail = "Bluetooth inspection unavailable on this device") }
        }
    }

    @SuppressLint("MissingPermission")
    fun initializeAndRegister(): Result<String> {
        refreshSnapshot()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return Result.failure(IllegalStateException("Bluetooth HID requires Android 9+ (API 28)."))
        }
        if (!hasBluetoothConnectPermission()) {
            return Result.failure(IllegalStateException("Grant Bluetooth Connect permission first."))
        }
        return try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter
                ?: return Result.failure(IllegalStateException("Bluetooth adapter unavailable."))
            if (!adapter.isEnabled) {
                return Result.failure(IllegalStateException("Turn ON Bluetooth first."))
            }

            val existing = hidDeviceProxy
            if (existing != null) {
                registerHidAppInternal(existing)
                return Result.success("Refreshing Bluetooth HID registration…")
            }

            val bound = adapter.getProfileProxy(
                context.applicationContext,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                        if (profile == BluetoothProfile.HID_DEVICE && proxy is BluetoothHidDevice) {
                            hidDeviceProxy = proxy
                            _state.update {
                                it.copy(
                                    isProfileBound = true,
                                    statusDetail = "HID profile bound; registering SDP descriptor…",
                                )
                            }
                            registerHidAppInternal(proxy)
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        if (profile == BluetoothProfile.HID_DEVICE) {
                            hidDeviceProxy = null
                            connectedDevice = null
                            _state.update {
                                it.copy(
                                    isProfileBound = false,
                                    isAppRegistered = false,
                                    connectedHostName = null,
                                    connectedHostAddress = null,
                                    statusDetail = "Bluetooth HID profile disconnected.",
                                )
                            }
                        }
                    }
                },
                BluetoothProfile.HID_DEVICE,
            )

            if (bound) {
                Result.success("Binding Bluetooth HID Device service…")
            } else {
                Result.failure(IllegalStateException("Device does not support Bluetooth HID Device role."))
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.localizedMessage ?: "Bluetooth HID initialization error."))
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun registerHidAppInternal(hidDevice: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "RakaDroid HID",
            "Wireless Keyboard & Touchpad Mouse",
            "RakaDroid",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            COMBO_HID_DESCRIPTOR,
        )

        val callback = object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                val pluggedName = if (hasBluetoothConnectPermission()) {
                    runCatching { pluggedDevice?.name }.getOrNull()
                } else {
                    null
                }
                _state.update {
                    it.copy(
                        isAppRegistered = registered,
                        statusDetail = if (registered) {
                            "Bluetooth HID ready (No Root). Pair with PC or tap Connect below."
                        } else {
                            "Bluetooth HID unregistered."
                        },
                        connectedHostName = pluggedName ?: it.connectedHostName,
                    )
                }
            }

            override fun onConnectionStateChanged(device: BluetoothDevice?, stateCode: Int) {
                val devName = if (hasBluetoothConnectPermission()) {
                    runCatching { device?.name }.getOrNull()
                } else {
                    null
                } ?: device?.address

                when (stateCode) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        connectedDevice = device
                        _state.update {
                            it.copy(
                                connectedHostName = devName ?: "Connected PC",
                                connectedHostAddress = device?.address,
                                statusDetail = "Bluetooth HID Connected to ${devName ?: "PC"}",
                            )
                        }
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        if (connectedDevice?.address == device?.address) {
                            connectedDevice = null
                        }
                        _state.update {
                            it.copy(
                                connectedHostName = null,
                                connectedHostAddress = null,
                                statusDetail = "Bluetooth HID registered • Waiting for host connection",
                            )
                        }
                    }
                    BluetoothProfile.STATE_CONNECTING -> {
                        _state.update {
                            it.copy(statusDetail = "Connecting Bluetooth HID to ${devName ?: "host"}…")
                        }
                    }
                }
            }
        }

        runCatching {
            hidDevice.registerApp(sdp, null, null, callbackExecutor, callback)
        }.onFailure { err ->
            _state.update {
                it.copy(statusDetail = "HID register failed: ${err.localizedMessage}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToHost(address: String): Result<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return Result.failure(IllegalStateException("Requires Android 9+"))
        }
        val proxy = hidDeviceProxy
            ?: return Result.failure(IllegalStateException("Tap 'Enable Bluetooth HID' first."))
        if (!hasBluetoothConnectPermission()) {
            return Result.failure(IllegalStateException("Bluetooth Connect permission required."))
        }
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val device = btManager?.adapter?.getRemoteDevice(address)
            ?: return Result.failure(IllegalStateException("Host device not found."))
        val ok = runCatching { proxy.connect(device) }.getOrDefault(false)
        return if (ok) {
            Result.success("Connecting to ${device.name ?: address}…")
        } else {
            Result.failure(IllegalStateException("Could not initiate HID link. Connect from PC Bluetooth settings."))
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectHost() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val proxy = hidDeviceProxy ?: return
        val dev = connectedDevice ?: return
        runCatching { proxy.disconnect(dev) }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendKeyboardShortcut(modifier: Int, keyCode: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                return@withContext Result.failure(IllegalStateException("Requires Android 9+"))
            }
            val proxy = hidDeviceProxy
                ?: return@withContext Result.failure(IllegalStateException("Enable Bluetooth HID first."))
            val host = connectedDevice
                ?: return@withContext Result.failure(IllegalStateException("No Bluetooth PC connected."))
            val press = byteArrayOf(modifier.toByte(), 0, keyCode.toByte(), 0, 0, 0, 0, 0)
            val release = ByteArray(8)
            val ok1 = proxy.sendReport(host, REPORT_ID_KEYBOARD, press)
            Thread.sleep(15)
            val ok2 = proxy.sendReport(host, REPORT_ID_KEYBOARD, release)
            if (ok1 && ok2) Result.success(Unit)
            else Result.failure(IllegalStateException("Bluetooth HID keyboard report failed."))
        }

    @SuppressLint("MissingPermission")
    suspend fun sendText(text: String, appendEnter: Boolean = true): Result<Int> =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                return@withContext Result.failure(IllegalStateException("Requires Android 9+"))
            }
            val proxy = hidDeviceProxy
                ?: return@withContext Result.failure(IllegalStateException("Enable Bluetooth HID first."))
            val host = connectedDevice
                ?: return@withContext Result.failure(IllegalStateException("No Bluetooth PC connected."))
            var count = 0
            for (ch in text) {
                val mapped = NetHardwareLabRepository.mapAsciiToHid(ch) ?: continue
                proxy.sendReport(
                    host,
                    REPORT_ID_KEYBOARD,
                    byteArrayOf(mapped.first.toByte(), 0, mapped.second.toByte(), 0, 0, 0, 0, 0),
                )
                Thread.sleep(8)
                proxy.sendReport(host, REPORT_ID_KEYBOARD, ByteArray(8))
                Thread.sleep(8)
                count++
            }
            if (appendEnter) {
                proxy.sendReport(
                    host,
                    REPORT_ID_KEYBOARD,
                    byteArrayOf(0, 0, 0x28, 0, 0, 0, 0, 0),
                )
                Thread.sleep(8)
                proxy.sendReport(host, REPORT_ID_KEYBOARD, ByteArray(8))
            }
            if (count == 0 && !appendEnter) {
                Result.failure(IllegalArgumentException("No supported ASCII characters."))
            } else {
                Result.success(count)
            }
        }

    @SuppressLint("MissingPermission")
    suspend fun sendMouseMove(dx: Int, dy: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return@withContext Result.failure(IllegalStateException("Requires Android 9+"))
        }
        val proxy = hidDeviceProxy ?: return@withContext Result.failure(IllegalStateException("HID not ready"))
        val host = connectedDevice ?: return@withContext Result.failure(IllegalStateException("No host connected"))
        val report = byteArrayOf(0, dx.coerceIn(-127, 127).toByte(), dy.coerceIn(-127, 127).toByte(), 0)
        val ok = proxy.sendReport(host, REPORT_ID_MOUSE, report)
        if (ok) Result.success(Unit) else Result.failure(IllegalStateException("Mouse move failed"))
    }

    @SuppressLint("MissingPermission")
    suspend fun sendMouseClick(rightClick: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return@withContext Result.failure(IllegalStateException("Requires Android 9+"))
        }
        val proxy = hidDeviceProxy
            ?: return@withContext Result.failure(IllegalStateException("Enable Bluetooth HID first."))
        val host = connectedDevice
            ?: return@withContext Result.failure(IllegalStateException("No Bluetooth PC connected."))
        val mask: Byte = if (rightClick) 0x02 else 0x01
        val ok1 = proxy.sendReport(host, REPORT_ID_MOUSE, byteArrayOf(mask, 0, 0, 0))
        Thread.sleep(15)
        val ok2 = proxy.sendReport(host, REPORT_ID_MOUSE, byteArrayOf(0, 0, 0, 0))
        if (ok1 && ok2) Result.success(Unit)
        else Result.failure(IllegalStateException("Bluetooth HID mouse click failed."))
    }

    fun release() {
        val proxy = hidDeviceProxy
        if (proxy != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { proxy.unregisterApp() }
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            runCatching { btManager?.adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy) }
        }
        hidDeviceProxy = null
        connectedDevice = null
    }

    companion object {
        private const val REPORT_ID_KEYBOARD = 1
        private const val REPORT_ID_MOUSE = 2

        // Combined Boot Keyboard (Report ID 1) + Relative Mouse (Report ID 2) HID Descriptor
        private val COMBO_HID_DESCRIPTOR = byteArrayOf(
            // Keyboard (Report ID 1)
            0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
            0x09.toByte(), 0x06.toByte(), // Usage (Keyboard)
            0xA1.toByte(), 0x01.toByte(), // Collection (Application)
            0x85.toByte(), 0x01.toByte(), //   Report ID (1)
            0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
            0x19.toByte(), 0xE0.toByte(), //   Usage Minimum (Left Control)
            0x29.toByte(), 0xE7.toByte(), //   Usage Maximum (Right GUI)
            0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
            0x25.toByte(), 0x01.toByte(), //   Logical Maximum (1)
            0x75.toByte(), 0x01.toByte(), //   Report Size (1)
            0x95.toByte(), 0x08.toByte(), //   Report Count (8)
            0x81.toByte(), 0x02.toByte(), //   Input (Data, Variable, Absolute)
            0x95.toByte(), 0x01.toByte(), //   Report Count (1)
            0x75.toByte(), 0x08.toByte(), //   Report Size (8)
            0x81.toByte(), 0x01.toByte(), //   Input (Constant)
            0x95.toByte(), 0x06.toByte(), //   Report Count (6)
            0x75.toByte(), 0x08.toByte(), //   Report Size (8)
            0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
            0x25.toByte(), 0x65.toByte(), //   Logical Maximum (101)
            0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
            0x19.toByte(), 0x00.toByte(), //   Usage Minimum (0)
            0x29.toByte(), 0x65.toByte(), //   Usage Maximum (101)
            0x81.toByte(), 0x00.toByte(), //   Input (Data, Array)
            0xC0.toByte(),                // End Collection

            // Mouse (Report ID 2)
            0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
            0x09.toByte(), 0x02.toByte(), // Usage (Mouse)
            0xA1.toByte(), 0x01.toByte(), // Collection (Application)
            0x85.toByte(), 0x02.toByte(), //   Report ID (2)
            0x09.toByte(), 0x01.toByte(), //   Usage (Pointer)
            0xA1.toByte(), 0x00.toByte(), //   Collection (Physical)
            0x05.toByte(), 0x09.toByte(), //     Usage Page (Button)
            0x19.toByte(), 0x01.toByte(), //     Usage Minimum (Button 1)
            0x29.toByte(), 0x03.toByte(), //     Usage Maximum (Button 3)
            0x15.toByte(), 0x00.toByte(), //     Logical Minimum (0)
            0x25.toByte(), 0x01.toByte(), //     Logical Maximum (1)
            0x95.toByte(), 0x03.toByte(), //     Report Count (3)
            0x75.toByte(), 0x01.toByte(), //     Report Size (1)
            0x81.toByte(), 0x02.toByte(), //     Input (Data, Variable, Absolute)
            0x95.toByte(), 0x01.toByte(), //     Report Count (1)
            0x75.toByte(), 0x05.toByte(), //     Report Size (5)
            0x81.toByte(), 0x01.toByte(), //     Input (Constant)
            0x05.toByte(), 0x01.toByte(), //     Usage Page (Generic Desktop)
            0x09.toByte(), 0x30.toByte(), //     Usage (X)
            0x09.toByte(), 0x31.toByte(), //     Usage (Y)
            0x09.toByte(), 0x38.toByte(), //     Usage (Wheel)
            0x15.toByte(), 0x81.toByte(), //     Logical Minimum (-127)
            0x25.toByte(), 0x7F.toByte(), //     Logical Maximum (127)
            0x75.toByte(), 0x08.toByte(), //     Report Size (8)
            0x95.toByte(), 0x03.toByte(), //     Report Count (3)
            0x81.toByte(), 0x06.toByte(), //     Input (Data, Variable, Relative)
            0xC0.toByte(),                //   End Collection
            0xC0.toByte(),                // End Collection
        )
    }
}

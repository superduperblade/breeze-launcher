@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.breeze.launcher.ui.setup

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.breeze.launcher.LauncherUiState
import org.breeze.launcher.LauncherViewModel
import org.breeze.launcher.ui.theme.BreezePalette

private data class WifiNetwork(
    val ssid: String,
    val capabilities: String,
    val level: Int,
) {
    val secured: Boolean
        get() = listOf("WEP", "WPA", "PSK", "SAE", "EAP", "OWE")
            .any { capabilities.contains(it, ignoreCase = true) }
}

private fun hasWifiPermissions(context: Context): Boolean =
    listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.NEARBY_WIFI_DEVICES,
    ).all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

private fun wifiSecurity(capabilities: String): Int = when {
    capabilities.contains("SAE", ignoreCase = true) -> WifiConfiguration.SECURITY_TYPE_SAE
    capabilities.contains("WEP", ignoreCase = true) -> WifiConfiguration.SECURITY_TYPE_WEP
    capabilities.contains("WPA", ignoreCase = true) || capabilities.contains("PSK", ignoreCase = true) ->
        WifiConfiguration.SECURITY_TYPE_PSK
    else -> WifiConfiguration.SECURITY_TYPE_OPEN
}

@Composable
fun WifiSetupStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
    requestKeyboard: (KeyboardRequest) -> Unit,
) {
    val context = LocalContext.current
    val wifiManager = remember { context.getSystemService(WifiManager::class.java) }
    var permissionsGranted by remember { mutableStateOf(hasWifiPermissions(context)) }
    var networks by remember { mutableStateOf(emptyList<WifiNetwork>()) }
    var scanning by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var connectedSsid by remember { mutableStateOf<String?>(null) }
    val rescanFocus = remember { FocusRequester() }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionsGranted = hasWifiPermissions(context)
    }

    fun currentSsid(): String? {
        val info = runCatching { wifiManager?.connectionInfo }.getOrNull() ?: return null
        val raw = info.ssid ?: return null
        return raw.trim('"').takeIf { it.isNotBlank() && it != WifiManager.UNKNOWN_SSID }
    }

    fun readScanResults() {
        val result = runCatching { wifiManager?.scanResults.orEmpty() }.getOrNull().orEmpty()
        val seen = HashSet<String>()
        val list = ArrayList<WifiNetwork>()
        for (scan in result.sortedByDescending { it.level }) {
            val ssid = scan.SSID?.takeIf { it.isNotBlank() } ?: continue
            if (!seen.add(ssid)) continue
            list.add(WifiNetwork(ssid = ssid, capabilities = scan.capabilities.orEmpty(), level = scan.level))
        }
        networks = list
        connectedSsid = currentSsid()
    }

    fun startScan() {
        if (wifiManager == null) {
            status = "Wi-Fi is not available on this device"
            return
        }
        scanning = true
        status = "Scanning for Wi-Fi networks..."
        if (!wifiManager.isWifiEnabled) {
            val enabled = runCatching { wifiManager.setWifiEnabled(true) }.getOrDefault(false)
            if (!enabled) {
                status = "Wi-Fi is off. Enable Wi-Fi in system settings or grant CHANGE_WIFI_STATE (privileged build)."
            }
        }
        val started = runCatching { wifiManager.startScan() }.getOrDefault(false)
        readScanResults()
        if (!started && networks.isEmpty()) {
            status = "Wi-Fi scan request was throttled or not permitted; trying saved results"
        }
    }

    fun connect(network: WifiNetwork, password: String) {
        val manager = wifiManager ?: return
        if (!manager.isWifiEnabled) {
            runCatching { manager.setWifiEnabled(true) }
        }
        val config = WifiConfiguration().apply {
            SSID = "\"${network.ssid}\""
            if (network.secured) {
                setSecurityParams(wifiSecurity(network.capabilities))
                preSharedKey = "\"$password\""
            } else {
                setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
            }
        }
        val netId = runCatching { manager.addNetwork(config) }.getOrDefault(-1)
        if (netId != -1) {
            runCatching {
                manager.disconnect()
                manager.enableNetwork(netId, true)
                manager.reconnect()
            }
            viewModel.setSetupWifiSsid(network.ssid)
            status = "Connecting to ${network.ssid}..."
            return
        }
        // Fallback for non-privileged/test builds where addNetwork is restricted.
        val suggestion = runCatching {
            WifiNetworkSuggestion.Builder().setSsid(network.ssid).apply {
                if (network.secured) {
                    if (network.capabilities.contains("SAE", ignoreCase = true)) {
                        setWpa3Passphrase(password)
                    } else {
                        setWpa2Passphrase(password)
                    }
                }
            }.build()
        }.getOrNull()
        if (suggestion != null) {
            val added = runCatching {
                manager.addNetworkSuggestions(listOf(suggestion))
            }.getOrDefault(-1)
            if (added == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
                viewModel.setSetupWifiSsid(network.ssid)
                status = "Wi-Fi network saved via system suggestion for ${network.ssid}"
                return
            }
        }
        status = "Could not connect to ${network.ssid}. Privileged Wi-Fi setup will be enabled in the Breeze system image."
    }

    fun choose(network: WifiNetwork) {
        if (network.secured) {
            requestKeyboard(
                KeyboardRequest(
                    title = "Wi-Fi password for ${network.ssid}",
                    hint = "Use the on-screen keyboard to enter the network password, then choose Done.",
                    secret = true,
                    onSubmit = { password -> connect(network, password) },
                    onCancel = {},
                ),
            )
        } else {
            requestKeyboard(
                KeyboardRequest(
                    title = "Connect to open network ${network.ssid}?",
                    hint = "Press Done to confirm, or Cancel to pick another network.",
                    initial = "",
                    onSubmit = { connect(network, "") },
                    onCancel = {},
                ),
            )
        }
    }

    DisposableEffect(permissionsGranted) {
        if (permissionsGranted) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                        scanning = false
                        readScanResults()
                        status = if (networks.isEmpty()) {
                            "No networks found yet. Make sure Wi-Fi is on and scan again."
                        } else {
                            "Found ${networks.size} Wi-Fi network(s)"
                        }
                    }
                }
            }
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                ContextCompat.RECEIVER_EXPORTED,
            )
            onDispose {
                runCatching { context.unregisterReceiver(receiver) }
            }
        } else {
            onDispose {}
        }
    }

    DisposableEffect(permissionsGranted) {
        if (permissionsGranted) {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    connectedSsid = currentSsid() ?: connectedSsid
                }
            }
            runCatching { cm?.registerDefaultNetworkCallback(callback) }
            onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
        } else {
            onDispose {}
        }
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.NEARBY_WIFI_DEVICES,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ),
            )
        }
    }
    LaunchedEffect(permissionsGranted) {
        if (permissionsGranted) {
            startScan()
            delay(150)
            runCatching { rescanFocus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            connectedSsid = currentSsid()
            delay(1500)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!permissionsGranted) {
            Text(
                text = "Wi-Fi scanning needs Nearby Wi-Fi / Location permissions. Use the button below to grant them.",
                color = palette.textSecondary,
                fontSize = 15.sp,
            )
            Button(onClick = {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.NEARBY_WIFI_DEVICES,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                    ),
                )
            }) {
                Text("Grant Wi-Fi permissions")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = { startScan() },
                modifier = Modifier.focusRequester(rescanFocus),
            ) {
                Text("Scan for Wi-Fi networks")
            }
            Text(
                text = when {
                    connectedSsid != null -> "Connected: $connectedSsid"
                    scanning -> "Scanning..."
                    else -> "Not connected"
                },
                color = if (connectedSsid != null) palette.accent else palette.textSecondary,
                fontSize = 16.sp,
            )
        }
        status?.let {
            Text(text = it, color = palette.textSecondary, fontSize = 15.sp)
        }
        if (ui.setupWifiSsid.isNotBlank()) {
            Text(
                text = "Saved setup network: ${ui.setupWifiSsid}",
                color = palette.accent,
                fontSize = 15.sp,
            )
        }

        if (networks.isEmpty()) {
            Text(
                text = "No networks listed yet. Choose Scan for Wi-Fi networks above.",
                color = palette.textSecondary,
                fontSize = 16.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            Text(
                text = "Available networks",
                color = palette.textSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            networks.forEach { network ->
                val isConnected = connectedSsid == network.ssid
                val marker = when {
                    isConnected -> "\u2713 Connected"
                    ui.setupWifiSsid == network.ssid -> "Saved"
                    network.secured -> "Secured"
                    else -> "Open"
                }
                Button(
                    onClick = { choose(network) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = network.ssid,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(text = marker, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

private data class BtEntry(
    val address: String,
    val name: String,
    val bondState: Int,
    val hid: Boolean,
) {
    val bonded: Boolean get() = bondState == BluetoothDevice.BOND_BONDED
    val bonding: Boolean get() = bondState == BluetoothDevice.BOND_BONDING
}

private fun hasBluetoothPermissions(context: Context): Boolean =
    listOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
    ).all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

@SuppressLint("MissingPermission")
private fun btDeviceName(device: BluetoothDevice): String =
    runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: runCatching { device.address }.getOrNull()
        ?: "Unknown Bluetooth device"

@SuppressLint("MissingPermission")
private fun isHidCandidate(device: BluetoothDevice, name: String): Boolean {
    val clazz = runCatching { device.bluetoothClass }.getOrNull()
    if (clazz != null) {
        if (clazz.doesClassMatch(BluetoothClass.PROFILE_HID)) return true
        if (clazz.majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL) return true
    }
    val lower = name.lowercase()
    return listOf("remote", "keyboard", "controller", "gamepad", "mouse").any { lower.contains(it) }
}

@SuppressLint("MissingPermission")
private fun inputDevicePresent(context: Context): Boolean {
    val im = context.getSystemService(InputManager::class.java) ?: return true
    return im.inputDeviceIds.any { id ->
        val device = im.getInputDevice(id) ?: return@any false
        if (device.isVirtual) return@any false
        val sources = device.sources
        (sources and InputDevice.SOURCE_KEYBOARD) != 0 ||
            (sources and InputDevice.SOURCE_DPAD) != 0 ||
            (sources and InputDevice.SOURCE_GAMEPAD) != 0 ||
            (sources and InputDevice.SOURCE_JOYSTICK) != 0
    }
}

@Composable
fun BluetoothSetupStep(
    ui: LauncherUiState,
    palette: BreezePalette,
    viewModel: LauncherViewModel,
) {
    val context = LocalContext.current
    val adapter = remember {
        context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: BluetoothAdapter.getDefaultAdapter()
    }
    var permissionsGranted by remember { mutableStateOf(hasBluetoothPermissions(context)) }
    var enabled by remember { mutableStateOf(runCatching { adapter?.isEnabled == true }.getOrDefault(false)) }
    var scanning by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var autoPairAttempted by remember { mutableStateOf(emptySet<String>()) }
    val foundDevices = remember { mutableStateMapOf<String, BluetoothDevice>() }
    val bondStates = remember { mutableStateMapOf<String, Int>() }
    val rescanFocus = remember { FocusRequester() }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionsGranted = hasBluetoothPermissions(context)
    }
    val enableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        enabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
        if (!enabled) {
            status = "Bluetooth enable request was cancelled or denied (result ${result.resultCode})"
        }
    }

    fun beginDiscovery() {
        val a = adapter ?: return
        if (!runCatching { a.isEnabled }.getOrDefault(false)) {
            status = "Bluetooth is currently off"
            enabled = false
            return
        }
        runCatching { a.cancelDiscovery() }
        val ok = runCatching { a.startDiscovery() }.getOrDefault(false)
        scanning = ok
        status = if (ok) {
            "Searching for nearby Bluetooth remotes, keyboards, headphones and controllers..."
        } else {
            "Bluetooth discovery could not start"
        }
        if (ok) {
            runCatching {
                a.bondedDevices.forEach { device ->
                    foundDevices[device.address] = device
                    bondStates[device.address] = device.bondState
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun requestEnableBluetooth() {
        val a = adapter ?: return
        if (runCatching { a.isEnabled }.getOrDefault(false)) {
            enabled = true
            beginDiscovery()
            return
        }
        val direct = runCatching { a.enable() }.getOrDefault(false)
        if (direct) {
            enabled = true
            beginDiscovery()
            return
        }
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { enableLauncher.launch(intent) }.isSuccess
        if (!launched) {
            status = "Bluetooth is off and could not be enabled from the wizard. Enable Bluetooth in system settings."
        }
    }

    fun pair(entry: BtEntry) {
        if (entry.bonded || entry.bonding) return
        val device = foundDevices[entry.address] ?: return
        val started = runCatching { device.createBond() }.getOrDefault(false)
        if (started) {
            bondStates[entry.address] = BluetoothDevice.BOND_BONDING
            status = "Pairing with ${entry.name}..."
        } else {
            status = "Could not start pairing with ${entry.name}"
        }
    }

    fun maybeAutoPair(device: BluetoothDevice, name: String) {
        val address = device.address
        if (address in autoPairAttempted) return
        if (inputDevicePresent(context)) return
        if (!isHidCandidate(device, name)) return
        autoPairAttempted = autoPairAttempted + address
        val started = runCatching { device.createBond() }.getOrDefault(false)
        if (started) {
            bondStates[address] = BluetoothDevice.BOND_BONDING
            status = "No input device detected - pairing $name automatically..."
        }
    }

    LaunchedEffect(Unit) {
        if (adapter == null) {
            status = "No Bluetooth adapter was found on this device"
            return@LaunchedEffect
        }
        if (!permissionsGranted) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                ),
            )
        }
    }

    LaunchedEffect(permissionsGranted) {
        if (permissionsGranted && adapter != null) {
            enabled = runCatching { adapter.isEnabled }.getOrDefault(false)
            if (!enabled) {
                requestEnableBluetooth()
            } else {
                beginDiscovery()
                delay(150)
                runCatching { rescanFocus.requestFocus() }
            }
        }
    }

    DisposableEffect(adapter, permissionsGranted) {
        if (adapter != null && permissionsGranted) {
            val receiver = object : BroadcastReceiver() {
                @SuppressLint("MissingPermission")
                override fun onReceive(c: Context?, intent: Intent?) {
                    when (intent?.action) {
                        BluetoothAdapter.ACTION_STATE_CHANGED -> {
                            enabled = adapter.isEnabled
                            if (enabled) {
                                beginDiscovery()
                            } else {
                                scanning = false
                                status = "Bluetooth is off"
                            }
                        }
                        BluetoothDevice.ACTION_FOUND -> {
                            val device = intent.getParcelableExtra(
                                BluetoothDevice.EXTRA_DEVICE,
                                BluetoothDevice::class.java,
                            ) ?: return
                            val name = btDeviceName(device)
                            foundDevices[device.address] = device
                            bondStates[device.address] = runCatching { device.bondState }.getOrDefault(
                                BluetoothDevice.BOND_NONE,
                            )
                            maybeAutoPair(device, name)
                        }
                        BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                            val device = intent.getParcelableExtra(
                                BluetoothDevice.EXTRA_DEVICE,
                                BluetoothDevice::class.java,
                            ) ?: return
                            val state = intent.getIntExtra(
                                BluetoothDevice.EXTRA_BOND_STATE,
                                BluetoothDevice.BOND_NONE,
                            )
                            val name = btDeviceName(device)
                            foundDevices[device.address] = device
                            bondStates[device.address] = state
                            when (state) {
                                BluetoothDevice.BOND_BONDED -> {
                                    status = "Paired with $name"
                                    viewModel.setSetupBluetoothDevice(name)
                                }
                                BluetoothDevice.BOND_NONE -> {
                                    if (status?.contains(name) == true && status?.startsWith("Pairing") == true) {
                                        status = "Pairing with $name did not complete"
                                    }
                                }
                                BluetoothDevice.BOND_BONDING -> status = "Pairing with $name..."
                            }
                        }
                        BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                            scanning = false
                            status = "Bluetooth search finished. Choose Rescan if your device was not found."
                            runCatching {
                                adapter.bondedDevices.forEach { d ->
                                    foundDevices[d.address] = d
                                    bondStates[d.address] = d.bondState
                                }
                            }
                        }
                    }
                }
            }
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter().apply {
                    addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                },
                ContextCompat.RECEIVER_EXPORTED,
            )
            onDispose {
                runCatching { context.unregisterReceiver(receiver) }
                runCatching { adapter.cancelDiscovery() }
            }
        } else {
            onDispose {}
        }
    }

    val entries = remember(
        foundDevices.toMap(),
        bondStates.toMap(),
    ) {
        foundDevices.values.map { device ->
            val address = device.address
            val name = btDeviceName(device)
            BtEntry(
                address = address,
                name = name,
                bondState = bondStates[address] ?: BluetoothDevice.BOND_NONE,
                hid = isHidCandidate(device, name),
            )
        }.sortedWith(
            compareBy<BtEntry> { !it.bonded }
                .thenBy { !it.hid }
                .thenBy { it.name.lowercase() },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (adapter == null) {
            Text(
                text = "Bluetooth is not available on this device.",
                color = palette.textSecondary,
                fontSize = 16.sp,
            )
            return@Column
        }
        if (!permissionsGranted) {
            Text(
                text = "Bluetooth pairing needs Nearby devices permissions. Use the button below to grant them.",
                color = palette.textSecondary,
                fontSize = 15.sp,
            )
            Button(onClick = {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.BLUETOOTH_SCAN,
                        Manifest.permission.BLUETOOTH_CONNECT,
                    ),
                )
            }) {
                Text("Grant Bluetooth permissions")
            }
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = { beginDiscovery() },
                modifier = Modifier.focusRequester(rescanFocus),
            ) {
                Text("Scan for Bluetooth devices")
            }
            if (!enabled) {
                Button(onClick = { requestEnableBluetooth() }) {
                    Text("Turn on Bluetooth")
                }
            }
            Text(
                text = when {
                    scanning -> "Scanning..."
                    enabled -> "Bluetooth on"
                    else -> "Bluetooth off"
                },
                color = if (enabled) palette.accent else palette.textSecondary,
                fontSize = 16.sp,
            )
        }

        status?.let {
            Text(text = it, color = palette.textSecondary, fontSize = 15.sp)
        }
        if (ui.setupBluetoothDevice.isNotBlank()) {
            Text(
                text = "Paired during setup: ${ui.setupBluetoothDevice}",
                color = palette.accent,
                fontSize = 15.sp,
            )
        }

        if (entries.isEmpty()) {
            Text(
                text = "No Bluetooth devices found yet. Put your remote, keyboard, controller or headphones into pairing mode, then choose Scan.",
                color = palette.textSecondary,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            Text(
                text = "Nearby and paired devices",
                color = palette.textSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            entries.forEach { entry ->
                val marker = when {
                    entry.bonded -> "\u2713 Paired"
                    entry.bonding -> "Pairing..."
                    entry.hid -> "Remote/input - Pair"
                    else -> "Pair"
                }
                Button(
                    onClick = { pair(entry) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.name,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(text = marker, fontSize = 14.sp)
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tip: If no input device is available yet, Breeze automatically tries to pair a nearby HID remote or keyboard it discovers.",
                color = palette.textSecondary,
                fontSize = 13.sp,
            )
        }
    }
}

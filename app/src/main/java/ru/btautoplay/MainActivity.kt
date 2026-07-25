package ru.btautoplay

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import ru.btautoplay.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: DevicesAdapter

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val denied = result.filterValues { !it }.keys
        if (denied.isNotEmpty()) {
            EventLog.add("Отклонены разрешения: ${denied.joinToString()}")
            Toast.makeText(this, "Нужны Bluetooth и уведомления", Toast.LENGTH_LONG).show()
        } else {
            EventLog.add("Разрешения выданы")
            refreshDevices()
            syncService()
        }
        updateStatus()
    }

    private val pickTargetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshTargetLabel()
        updateStatus()
        if (Prefs.shouldRunService()) {
            BtMonitorService.refreshKeeper(this)
        }
    }

    private val logListener: () -> Unit = {
        runOnUiThread { binding.logText.text = EventLog.text() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        EventLog.init(this)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyEdgeToEdgeInsets(binding.root)

        adapter = DevicesAdapter { mac, selected ->
            val set = Prefs.selectedMacs().toMutableSet()
            if (selected) set += mac.uppercase() else set.remove(mac.uppercase())
            Prefs.setSelectedMacs(set)
            EventLog.add(if (selected) "Добавлен триггер $mac" else "Убран триггер $mac")
            refreshDevices()
        }
        binding.devicesList.layoutManager = LinearLayoutManager(this)
        binding.devicesList.adapter = adapter

        binding.enabledSwitch.isChecked = Prefs.enabled
        binding.keepPlayerServiceSwitch.isChecked = Prefs.keepPlayerService
        binding.autoRestartPlayerSwitch.isChecked = Prefs.autoRestartPlayer
        binding.autoRestartOnlyWhenBtSwitch.isChecked = Prefs.autoRestartOnlyWhenBtConnected
        binding.allowForegroundLaunchSwitch.isChecked = Prefs.allowForegroundLaunch
        binding.delayInput.setText(Prefs.delayMs.toString())
        binding.autoRestartDelayInput.setText(Prefs.autoRestartDelaySec.toString())
        updateKeeperChildrenVisibility()

        binding.enabledSwitch.setOnCheckedChangeListener { _, isChecked ->
            Prefs.enabled = isChecked
            EventLog.add(if (isChecked) "Автозапуск BT включён" else "Автозапуск BT выключен")
            syncService()
            updateStatus()
        }

        binding.keepPlayerServiceSwitch.setOnCheckedChangeListener { _, isChecked ->
            Prefs.keepPlayerService = isChecked
            EventLog.add(
                if (isChecked) "Keeper плеера включён" else "Keeper плеера выключен"
            )
            updateKeeperChildrenVisibility()
            syncService()
            updateStatus()
        }

        binding.autoRestartPlayerSwitch.setOnCheckedChangeListener { _, isChecked ->
            Prefs.autoRestartPlayer = isChecked
            EventLog.add(
                if (isChecked) {
                    "Автоперезапуск плеера включён (${Prefs.autoRestartDelaySec} с)"
                } else {
                    "Автоперезапуск плеера выключен"
                }
            )
            updateKeeperChildrenVisibility()
            updateStatus()
        }

        binding.autoRestartOnlyWhenBtSwitch.setOnCheckedChangeListener { _, isChecked ->
            Prefs.autoRestartOnlyWhenBtConnected = isChecked
            EventLog.add(
                if (isChecked) {
                    "Автоперезапуск только при выбранном BT"
                } else {
                    "Автоперезапуск без привязки к BT"
                }
            )
            updateStatus()
        }

        binding.allowForegroundLaunchSwitch.setOnCheckedChangeListener { _, isChecked ->
            Prefs.allowForegroundLaunch = isChecked
            EventLog.add(
                if (isChecked) {
                    "Разрешён вывод плеера на весь экран"
                } else {
                    "Только фоновый старт плеера (без UI)"
                }
            )
            updateStatus()
        }

        binding.pickTargetButton.setOnClickListener {
            pickTargetLauncher.launch(Intent(this, TargetAppPickerActivity::class.java))
        }

        binding.refreshDevicesButton.setOnClickListener {
            ensureRuntimePermissions()
            refreshDevices()
        }

        binding.testButton.setOnClickListener {
            saveDelayFromUi()
            MediaKick.kick(this, "ручной тест")
        }

        binding.permissionsButton.setOnClickListener {
            openAppSettings()
        }

        binding.notificationListenerButton.setOnClickListener {
            MediaNotificationListener.openSettings(this)
            Toast.makeText(
                this,
                "Включите BT AutoPlay в списке доступа к уведомлениям",
                Toast.LENGTH_LONG
            ).show()
            EventLog.add("Открыты настройки Notification Listener")
        }

        binding.clearLogButton.setOnClickListener {
            EventLog.clear()
            binding.logText.text = EventLog.text()
        }

        binding.delayInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) saveDelayFromUi()
        }
        binding.autoRestartDelayInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) saveAutoRestartDelayFromUi()
        }

        ensureRuntimePermissions()
        refreshDevices()
        refreshTargetLabel()
        syncService()
        updateStatus()
        binding.logText.text = EventLog.text()
    }

    override fun onStart() {
        super.onStart()
        EventLog.addListener(logListener)
        binding.logText.text = EventLog.text()
        refreshTargetLabel()
        updateStatus()
    }

    override fun onStop() {
        saveDelayFromUi()
        saveAutoRestartDelayFromUi()
        EventLog.removeListener(logListener)
        super.onStop()
    }

    private fun saveDelayFromUi() {
        val value = binding.delayInput.text?.toString()?.toLongOrNull() ?: return
        Prefs.delayMs = value
        binding.delayInput.setText(Prefs.delayMs.toString())
    }

    private fun saveAutoRestartDelayFromUi() {
        val value = binding.autoRestartDelayInput.text?.toString()?.toLongOrNull() ?: return
        Prefs.autoRestartDelaySec = value
        binding.autoRestartDelayInput.setText(Prefs.autoRestartDelaySec.toString())
    }

    private fun updateKeeperChildrenVisibility() {
        val keeperOn = Prefs.keepPlayerService
        binding.keeperChildrenGroup.visibility =
            if (keeperOn) android.view.View.VISIBLE else android.view.View.GONE
        binding.autoRestartDelayGroup.visibility =
            if (keeperOn && Prefs.autoRestartPlayer) {
                android.view.View.VISIBLE
            } else {
                android.view.View.GONE
            }
    }

    private fun syncService() {
        if (Prefs.shouldRunService()) {
            BtMonitorService.start(this)
        } else {
            BtMonitorService.stop(this)
        }
    }

    private fun updateStatus() {
        val selected = Prefs.selectedMacs().size
        val modes = buildList {
            if (Prefs.enabled) add("BT-play")
            if (Prefs.keepPlayerService) add("keeper")
            if (Prefs.autoRestartPlayer) {
                val gate = if (Prefs.autoRestartOnlyWhenBtConnected) "@BT" else ""
                add("restart ${Prefs.autoRestartDelaySec}s$gate")
            }
        }.joinToString("+").ifBlank { "idle" }
        val service = if (Prefs.shouldRunService()) "служба работает ($modes)" else "служба остановлена"
        val notif = if (MediaNotificationListener.isEnabled(this)) {
            "NL: ok"
        } else {
            "NL: выкл"
        }
        binding.statusText.text =
            "Target: ${Prefs.targetPackage}\nВыбрано устройств: $selected · $service · $notif"
    }

    private fun refreshTargetLabel() {
        val pkg = Prefs.targetPackage
        val label = try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info)?.toString() ?: pkg
        } catch (_: PackageManager.NameNotFoundException) {
            "$pkg (не установлено)"
        }
        binding.targetAppLabel.text = label
        binding.targetAppPackage.text = pkg
    }

    private fun refreshDevices() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            adapter.submit(emptyList())
            EventLog.add("Нет BLUETOOTH_CONNECT — список устройств пуст")
            return
        }

        val adapterBt = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapterBt == null) {
            adapter.submit(emptyList())
            EventLog.add("Bluetooth недоступен на устройстве")
            return
        }

        val bonded = try {
            adapterBt.bondedDevices.orEmpty()
        } catch (t: SecurityException) {
            EventLog.add("Нет доступа к bonded: ${t.message}")
            emptySet()
        }

        val selected = Prefs.selectedMacs()
        val items = bonded
            .map { device ->
                val mac = device.address.uppercase()
                val name = try {
                    device.name?.takeIf { it.isNotBlank() } ?: "Без имени"
                } catch (_: SecurityException) {
                    "Без имени"
                }
                BtDeviceItem(name = name, mac = mac, selected = selected.contains(mac))
            }
            .sortedWith(compareByDescending<BtDeviceItem> { it.selected }.thenBy { it.name.lowercase() })

        adapter.submit(items)
        updateStatus()
        if (items.isEmpty()) {
            EventLog.add("Сопряжённых BT-устройств нет")
        }
    }

    private fun ensureRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            needed += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        )
        startActivity(intent)
        Toast.makeText(
            this,
            "Включите автозапуск и фон без ограничений",
            Toast.LENGTH_LONG
        ).show()
    }
}

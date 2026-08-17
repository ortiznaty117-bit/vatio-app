package com.example.vatio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Date

class MainActivity : AppCompatActivity(), SensorEventListener {

    // Vistas
    private lateinit var tvBatteryPct: TextView
    private lateinit var tvBatteryStatus: TextView
    private lateinit var progressBattery: ProgressBar
    private lateinit var switchEco: Switch
    private lateinit var switchSync: Switch
    private lateinit var tvNetworkType: TextView
    private lateinit var tvSyncInterval: TextView
    private lateinit var switchAutoBrightness: Switch
    private lateinit var tvLightSensor: TextView
    private lateinit var tvBrightnessApplied: TextView
    private lateinit var radioGroupLocation: RadioGroup
    private lateinit var tvLog: TextView

    // Sensores y sistema
    private lateinit var sensorManager: SensorManager
    private var lightSensor: Sensor? = null
    private lateinit var connectivityManager: ConnectivityManager

    // Estado
    private var ecoMode = false
    private var smartSync = true
    private var autoBrightness = true
    private var currentNetwork = "desconocida"
    private var logBuffer = StringBuilder()

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                val pct = (level * 100 / scale)
                updateBatteryUI(pct)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Enlazar vistas
        tvBatteryPct = findViewById(R.id.tvBatteryPct)
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus)
        progressBattery = findViewById(R.id.progressBattery)
        switchEco = findViewById(R.id.switchEco)
        switchSync = findViewById(R.id.switchSync)
        tvNetworkType = findViewById(R.id.tvNetworkType)
        tvSyncInterval = findViewById(R.id.tvSyncInterval)
        switchAutoBrightness = findViewById(R.id.switchAutoBrightness)
        tvLightSensor = findViewById(R.id.tvLightSensor)
        tvBrightnessApplied = findViewById(R.id.tvBrightnessApplied)
        radioGroupLocation = findViewById(R.id.radioGroupLocation)
        tvLog = findViewById(R.id.tvLog)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        setupListeners()
        checkNetworkType()
        updateSyncInfo()
        addLog("Sistema iniciado")

        if (lightSensor == null) {
            tvLightSensor.text = "Este dispositivo no tiene sensor de luz disponible"
        }
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        lightSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(batteryReceiver)
        sensorManager.unregisterListener(this)
    }

    private fun setupListeners() {
        switchEco.setOnCheckedChangeListener { _, isChecked ->
            ecoMode = isChecked
            tvBatteryStatus.text = if (ecoMode) "Ahorro activo: consumo reducido" else "Consumo normal"
            addLog(if (ecoMode) "Modo ahorro activado" else "Modo ahorro desactivado")
            updateSyncInfo()
            if (ecoMode) applyBrightness(cap = 40)
        }

        switchSync.setOnCheckedChangeListener { _, isChecked ->
            smartSync = isChecked
            addLog(if (smartSync) "Sincronización inteligente activada" else "Sincronización pausada")
            updateSyncInfo()
        }

        switchAutoBrightness.setOnCheckedChangeListener { _, isChecked ->
            autoBrightness = isChecked
            addLog(if (autoBrightness) "Brillo automático activado" else "Brillo automático desactivado")
        }

        radioGroupLocation.setOnCheckedChangeListener { _, checkedId ->
            val label = when (checkedId) {
                R.id.radioCasa -> "Casa: Wi-Fi preferido"
                R.id.radioTrabajo -> "Trabajo: Wi-Fi + Bluetooth activos"
                else -> "Fuera: usando datos móviles"
            }
            addLog("Ubicación cambiada → $label")
        }
    }

    private fun updateBatteryUI(pct: Int) {
        tvBatteryPct.text = "$pct%"
        progressBattery.progress = pct
        if (!ecoMode) {
            tvBatteryStatus.text = if (pct <= 20) "Batería baja — se sugiere modo ahorro" else "Consumo normal"
        }
        if (pct <= 20 && !ecoMode) {
            switchEco.isChecked = true // activación automática al 20%
        }
    }

    private fun checkNetworkType() {
        val network = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(network)
        currentNetwork = when {
            caps == null -> "sin conexión"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "datos"
            else -> "otra"
        }
        tvNetworkType.text = "Red actual: ${
            when (currentNetwork) {
                "wifi" -> "Wi-Fi"
                "datos" -> "Datos móviles"
                "sin conexión" -> "Sin conexión"
                else -> "Otra"
            }
        }"
    }

    private fun updateSyncInfo() {
        checkNetworkType()
        if (!smartSync) {
            tvSyncInterval.text = "Sincronización manual"
            return
        }
        val interval = when {
            ecoMode && currentNetwork == "wifi" -> 30
            ecoMode -> 45
            currentNetwork == "wifi" -> 5
            currentNetwork == "datos" -> 15
            else -> 60
        }
        tvSyncInterval.text = "Próxima sincronización en $interval min"
    }

    private fun applyBrightness(cap: Int? = null) {
        val lux = lastLux ?: 500f
        var target = ((lux / 2000f) * 100).toInt().coerceIn(8, 100)
        if (cap != null) target = target.coerceAtMost(cap)
        tvBrightnessApplied.text = "Brillo aplicado: $target%"

        // Ajusta el brillo de la ventana de esta app (no requiere permisos especiales)
        val params = window.attributes
        params.screenBrightness = target / 100f
        window.attributes = params
    }

    private var lastLux: Float? = null

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_LIGHT) {
            val lux = event.values[0]
            lastLux = lux
            tvLightSensor.text = "Sensor de luz: ${lux.toInt()} lx"
            if (autoBrightness) {
                applyBrightness(cap = if (ecoMode) 40 else null)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun addLog(message: String) {
        val time = DateFormat.format("HH:mm:ss", Date())
        logBuffer.insert(0, "[$time] $message\n")
        tvLog.text = logBuffer.toString()
    }
}

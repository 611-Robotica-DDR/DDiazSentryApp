package com.ddrsoft.sentryapp

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.io.InputStream
import java.io.OutputStream
import java.util.*

class MainActivity : ComponentActivity() {

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bluetoothSocket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var inputStream: InputStream? = null
    private val MY_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    // Variables de estado para la UI
    private var isConnected = mutableStateOf(false)
    private var isAlarmActive = mutableStateOf(false)
    private var motionDetected = mutableStateOf(false)

    // Solicitud de permisos
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.all { it }) {
            connectBT()
        } else {
            Toast.makeText(this, "Permisos denegados", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter

        setContent {
            SentryAppUI(
                isConnected = isConnected.value,
                isAlarmActive = isAlarmActive.value,
                motionDetected = motionDetected.value,
                onConnectClick = { checkPermissionsAndConnect() },
                onToggleAlarm = { toggleAlarm() }
            )
        }
    }

    private fun checkPermissionsAndConnect() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        }

        val missingPermissions = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isEmpty()) {
            connectBT()
        } else {
            requestPermissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectBT() {
        if (bluetoothAdapter == null || !bluetoothAdapter!!.isEnabled) {
            Toast.makeText(this, "Enciende el Bluetooth primero", Toast.LENGTH_SHORT).show()
            return
        }

        // Buscar el módulo por su nombre exacto en mayúsculas
        val pairedDevices: Set<BluetoothDevice>? = bluetoothAdapter?.bondedDevices
        val hc05Device = pairedDevices?.find { it.name == "VERDOSO" }

        if (hc05Device == null) {
            Toast.makeText(this, "Vincula el módulo VERDOSO en los ajustes primero", Toast.LENGTH_LONG).show()
            return
        }

        Thread {
            try {
                bluetoothSocket = hc05Device.createRfcommSocketToServiceRecord(MY_UUID)
                bluetoothAdapter?.cancelDiscovery()
                bluetoothSocket?.connect()

                outputStream = bluetoothSocket?.outputStream
                inputStream = bluetoothSocket?.inputStream

                runOnUiThread {
                    isConnected.value = true
                    Toast.makeText(this, "Conectado a VERDOSO", Toast.LENGTH_SHORT).show()
                }
                startListening()
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Error de conexión", Toast.LENGTH_SHORT).show()
                }
                try { bluetoothSocket?.close() } catch (ex: Exception) {}
            }
        }.start()
    }

    // LECTURA ROBUSTA: Acumulador para evitar fragmentación de datos
    private fun startListening() {
        val buffer = ByteArray(1024)
        var bytes: Int
        val messageBuilder = StringBuilder()

        Thread {
            while (isConnected.value) {
                try {
                    bytes = inputStream?.read(buffer) ?: 0
                    if (bytes > 0) {
                        val incomingMessage = String(buffer, 0, bytes)
                        messageBuilder.append(incomingMessage)

                        // Buscamos si ya llegó el salto de línea (\n)
                        var endOfLineIndex = messageBuilder.indexOf("\n")
                        while (endOfLineIndex != -1) {
                            // Extraemos el mensaje completo
                            val completeMessage = messageBuilder.substring(0, endOfLineIndex)
                            // Borramos el mensaje procesado del acumulador
                            messageBuilder.delete(0, endOfLineIndex + 1)

                            // Ahora sí evaluamos con seguridad
                            if (completeMessage.contains("M:1")) {
                                runOnUiThread { motionDetected.value = true }
                            } else if (completeMessage.contains("M:0")) {
                                runOnUiThread { motionDetected.value = false }
                            }

                            // Revisamos si hay otro salto de línea en el buffer restante
                            endOfLineIndex = messageBuilder.indexOf("\n")
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread { isConnected.value = false }
                    break
                }
            }
        }.start()
    }

    private fun toggleAlarm() {
        if (!isConnected.value) {
            Toast.makeText(this, "Conéctate primero", Toast.LENGTH_SHORT).show()
            return
        }

        isAlarmActive.value = !isAlarmActive.value
        val command = if (isAlarmActive.value) "1" else "0"

        try {
            outputStream?.write(command.toByteArray())
            if (!isAlarmActive.value) {
                motionDetected.value = false // Reiniciar UI al desactivar
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Error al enviar comando", Toast.LENGTH_SHORT).show()
            isConnected.value = false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { bluetoothSocket?.close() } catch (e: Exception) {}
    }
}

// ------ INTERFAZ GRÁFICA (Jetpack Compose) ------
@Composable
fun SentryAppUI(
    isConnected: Boolean,
    isAlarmActive: Boolean,
    motionDetected: Boolean,
    onConnectClick: () -> Unit,
    onToggleAlarm: () -> Unit
) {
    // Colores basados en tu mockup
    val bgColor = Color(0xFFF8C8C8)
    val grayLed = Color(0xFF8D99A5)
    val redLed = Color(0xFFD64541)
    val textGreen = Color(0xFF2E7D32)
    val btnBlue = Color(0xFF1E3A8A)
    val btnRed = Color(0xFFE53935)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))

        // Títulos
        Text("Sentry", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color.DarkGray)
        Text("Detector de movimiento", fontSize = 18.sp, color = Color.Gray)

        Spacer(modifier = Modifier.height(50.dp))

        // Círculo del LED
        val currentColor = if (motionDetected && isAlarmActive) redLed else grayLed
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(currentColor)
                .border(4.dp, Color.DarkGray, CircleShape)
        )

        Spacer(modifier = Modifier.height(16.dp))
        Text("LED rojo", fontSize = 16.sp, color = Color.DarkGray)

        Spacer(modifier = Modifier.height(40.dp))

        // Caja de Estado
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(16.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Estado", fontSize = 14.sp, color = Color.Gray, modifier = Modifier.align(Alignment.Start))
                Spacer(modifier = Modifier.height(8.dp))
                if (motionDetected && isAlarmActive) {
                    Text("MOVIMIENTO DETECTADO", color = redLed, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text("Sin movimiento", color = textGreen, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Spacer(modifier = Modifier.height(40.dp))

        // Botón Activar/Desactivar
        Button(
            onClick = onToggleAlarm,
            colors = ButtonDefaults.buttonColors(containerColor = if (isAlarmActive) btnRed else btnBlue),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
        ) {
            Text(
                if (isAlarmActive) "DESACTIVAR" else "Activar alarma",
                fontSize = 20.sp,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Conexión Bluetooth inferior
        Text(if (isConnected) "Conectado" else "Desconectado", color = Color.Gray)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onConnectClick,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = btnBlue)
        ) {
            Text("Conectarse")
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}
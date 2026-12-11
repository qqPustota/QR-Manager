package com.qqpustota.qrmanager

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as NativeColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QRManagerApp() }
    }
}

private enum class QRType(val label: String, val hint: String) {
    TEXT("Текст", "Введите любой текст"),
    URL("Ссылка", "https://example.com"),
    PHONE("Телефон", "+79991234567"),
    SMS("SMS", "Номер; сообщение"),
    WIFI("Wi-Fi", "Название сети"),
    EMAIL("Email", "name@example.com"),
    CONTACT("Контакт", "Имя")
}
private data class HistoryItem(val type: String, val data: String, val time: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QRManagerApp() {
    val context = LocalContext.current
    var type by remember { mutableStateOf(QRType.TEXT) }
    var value by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var third by remember { mutableStateOf("") }
    var wifiPassword by remember { mutableStateOf("") }
    var wifiSecurity by remember { mutableStateOf("WPA") }
    var fg by remember { mutableStateOf(Color(0xFF172554)) }
    var bg by remember { mutableStateOf(Color.White) }
    var qr by remember { mutableStateOf<Bitmap?>(null) }
    var payload by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(readHistory(context)) }
    var historyOpen by remember { mutableStateOf(false) }
    var colorsOpen by remember { mutableStateOf(false) }
    val darkPresets = listOf(Color(0xFF172554), Color(0xFF111827), Color(0xFF166534), Color(0xFF7C2D12), Color(0xFF6B21A8), Color(0xFFBE123C), Color(0xFF0369A1), Color.Black)
    val lightPresets = listOf(Color.White, Color(0xFFF1F5F9), Color(0xFFFFF7ED), Color(0xFFECFDF5))

    fun makePayload(): String = when (type) {
        QRType.TEXT -> value
        QRType.URL -> if (value.startsWith("http://") || value.startsWith("https://")) value else "https://$value"
        QRType.PHONE -> "tel:$value"
        QRType.SMS -> {
            val p = value.split(";", limit = 2)
            "SMSTO:${p.getOrElse(0) { "" }}:${p.getOrElse(1) { "" }}"
        }
        QRType.WIFI -> "WIFI:T:$wifiSecurity;S:$value;P:$wifiPassword;;"
        QRType.EMAIL -> "mailto:$value"
        QRType.CONTACT -> "BEGIN:VCARD\nVERSION:3.0\nFN:$value\nTEL:$second\nEMAIL:$third\nEND:VCARD"
    }

    fun createQr(text: String): Bitmap {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2
        )
        val matrix = MultiFormatWriter().encode(text, BarcodeFormat.QR_CODE, 900, 900, hints)
        return Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).also { bitmap ->
            for (x in 0 until matrix.width) for (y in 0 until matrix.height) {
                bitmap.setPixel(x, y, if (matrix[x, y]) fg.toArgb() else bg.toArgb())
            }
        }
    }

    fun generate(text: String = makePayload()) {
        val clean = text.trim()
        if (clean.isBlank()) { error = "Сначала заполните данные"; return }
        try {
            qr = createQr(clean)
            payload = clean
            error = null
            val newHistory = (listOf(HistoryItem(type.name, clean, System.currentTimeMillis())) + history).distinctBy { it.data }.take(30)
            history = newHistory
            writeHistory(context, newHistory)
        } catch (_: Exception) { error = "Не удалось создать QR-код. Проверьте данные." }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Column {
                Text("QR Manager", fontWeight = FontWeight.Bold)
                Text("Генератор QR-кодов офлайн", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } },
            actions = { IconButton(onClick = { historyOpen = true }) { Icon(Icons.Default.History, "История") } }
        )
    }) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Что закодируем?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QRType.entries.forEach { item ->
                    FilterChip(
                        selected = type == item,
                        onClick = { type = item; value = ""; second = ""; third = ""; qr = null; error = null },
                        label = { Text(item.label) },
                        leadingIcon = if (type == item) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null
                    )
                }
            }
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (type) {
                        QRType.WIFI -> {
                            OutlinedTextField(value, { value = it }, label = { Text("Название сети (SSID)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(wifiPassword, { wifiPassword = it }, label = { Text("Пароль сети") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("WPA", "WEP", "nopass").forEach { security ->
                                    FilterChip(wifiSecurity == security, { wifiSecurity = security }, label = { Text(security) })
                                }
                            }
                        }
                        QRType.CONTACT -> {
                            OutlinedTextField(value, { value = it }, label = { Text("Имя") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(second, { second = it }, label = { Text("Телефон") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(third, { third = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        }
                        else -> OutlinedTextField(
                            value, { value = it }, label = { Text(type.label) }, placeholder = { Text(type.hint) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = if (type == QRType.TEXT || type == QRType.SMS) 3 else 1,
                            keyboardOptions = KeyboardOptions(keyboardType = when (type) {
                                QRType.PHONE -> KeyboardType.Phone
                                QRType.EMAIL -> KeyboardType.Email
                                else -> KeyboardType.Text
                            })
                        )
                    }
                    Text("Данные не отправляются в интернет и остаются на устройстве.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedCard(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Оформление", fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { colorsOpen = !colorsOpen }) {
                            Icon(Icons.Default.Palette, null, Modifier.size(18.dp)); Spacer(Modifier.width(5.dp))
                            Text(if (colorsOpen) "Скрыть" else "Цвета")
                        }
                    }
                    if (colorsOpen) {
                        Text("Цвет QR-кода", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            darkPresets.forEach { c -> ColorChoice(c, fg == c) { fg = c; qr = null } }
                        }
                        Text("Цвет фона", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            lightPresets.forEach { c -> ColorChoice(c, bg == c) { bg = c; qr = null } }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(18.dp).clip(CircleShape).background(fg))
                        Text("QR", style = MaterialTheme.typography.bodySmall)
                        Box(Modifier.size(18.dp).clip(CircleShape).background(bg).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        Text("Фон", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Button(onClick = { generate() }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.QrCode2, null); Spacer(Modifier.width(8.dp)); Text("Создать QR-код", fontWeight = FontWeight.Bold)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            qr?.let { image ->
                Card(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Ваш QR-код готов", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Image(image.asImageBitmap(), "QR-код", Modifier.size(240.dp).clip(RoundedCornerShape(8.dp)).background(Color.White))
                        Text(payload, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { savePng(context, image) { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Download, null); Spacer(Modifier.width(5.dp)); Text("Сохранить")
                            }
                            Button(onClick = { sharePng(context, image) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Share, null); Spacer(Modifier.width(5.dp)); Text("Поделиться")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (historyOpen) ModalBottomSheet(onDismissRequest = { historyOpen = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("История", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = { history = emptyList(); writeHistory(context, history) }) { Text("Очистить") }
            }
            if (history.isEmpty()) Text("Здесь пока пусто", color = MaterialTheme.colorScheme.onSurfaceVariant)
            history.forEach { item ->
                ListItem(
                    headlineContent = { Text(runCatching { QRType.valueOf(item.type).label }.getOrDefault("QR")) },
                    supportingContent = { Text(item.data, maxLines = 2) },
                    leadingContent = { Icon(Icons.Default.QrCode, null) },
                    trailingContent = {
                        IconButton(onClick = {
                            try { qr = createQr(item.data); payload = item.data; historyOpen = false }
                            catch (_: Exception) { Toast.makeText(context, "Не удалось восстановить QR", Toast.LENGTH_SHORT).show() }
                        }) { Icon(Icons.Default.Refresh, "Создать снова") }
                    },
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("QR data", item.data))
                        Toast.makeText(context, "Данные скопированы", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}

@Composable
private fun ColorChoice(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(color)
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(Icons.Default.Check, null, tint = if (color.luminance() < 0.5f) Color.White else Color.Black, modifier = Modifier.size(17.dp))
    }
}

private fun Color.toArgb(): Int = NativeColor.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

private fun savePng(context: Context, bitmap: Bitmap, callback: (String) -> Unit) {
    try {
        val name = "QR_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/QR Manager")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("No media URI")
        context.contentResolver.openOutputStream(uri)?.use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) error("PNG failed") }
        callback("QR-код сохранён в галерею")
    } catch (_: Exception) { callback("Не удалось сохранить изображение") }
}

private fun sharePng(context: Context, bitmap: Bitmap) {
    try {
        val dir = File(context.cacheDir, "shared_qr").apply { mkdirs() }
        val file = File(dir, "qr_share.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".provider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Поделиться QR-кодом"))
    } catch (_: Exception) { Toast.makeText(context, "Не удалось подготовить изображение", Toast.LENGTH_SHORT).show() }
}

private fun writeHistory(context: Context, items: List<HistoryItem>) {
    val array = JSONArray()
    items.forEach { array.put(JSONObject().put("type", it.type).put("data", it.data).put("time", it.time)) }
    context.getSharedPreferences("qr_manager", Context.MODE_PRIVATE).edit().putString("history", array.toString()).apply()
}
private fun readHistory(context: Context): List<HistoryItem> = try {
    val array = JSONArray(context.getSharedPreferences("qr_manager", Context.MODE_PRIVATE).getString("history", "[]"))
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        HistoryItem(item.getString("type"), item.getString("data"), item.optLong("time"))
    }
} catch (_: Exception) { emptyList() }

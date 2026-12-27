package com.you.ai.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AiProvider(val id: Long, var name: String, var baseUrl: String, var apiKey: String, var model: String)

object ProviderAiStore {
    // Prefs terpisah, sengaja TIDAK masuk BackupManager.PREF_FILES.
    private const val PREFS = "youai_provider_ai_secrets"
    fun load(context: Context): MutableList<AiProvider> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("providers", null)
        if (raw.isNullOrBlank()) return presets()
        return runCatching {
            val arr = JSONArray(raw)
            var needsMigration = false
            val list = MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val storedKey = o.optString("apiKey")
                // Key plain lama (sebelum enkripsi) wajib termigrasi saat load,
                // bukan menunggu save berikutnya.
                if (storedKey.isNotBlank() && !storedKey.startsWith("enc:")) needsMigration = true
                var baseUrl = o.optString("baseUrl").trim()
                // Base URL http lama dinaikkan ke https saat load; yang bukan
                // http/https tetap ditolak httpJson dan form Simpan.
                if (baseUrl.startsWith("http://", ignoreCase = true)) {
                    baseUrl = "https://" + baseUrl.substring(7); needsMigration = true
                }
                AiProvider(o.optLong("id", i.toLong()), o.optString("name"), baseUrl, decryptKey(storedKey), o.optString("model"))
            }
            // Tulis ulang langsung (commit sinkron di save) supaya key plain
            // lama terhapus dari SharedPreferences dan base URL tersimpan https.
            // v0.4.59: preset baru (Orbio) ikut muncul di instalasi lama.
            presets().forEach { preset ->
                if (list.none { it.name.equals(preset.name, true) }) {
                    list.add(preset); needsMigration = true
                }
            }
            if (needsMigration) save(context, list)
            list
        }.getOrElse { presets() }
    }
    fun save(context: Context, list: List<AiProvider>) {
        val arr = JSONArray(); list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("baseUrl", it.baseUrl).put("apiKey", encryptKey(it.apiKey)).put("model", it.model)) }
        // commit() sinkron: migrasi key plain tidak boleh tertinggal di disk
        // kalau proses mati sebelum apply() sempat menulis.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("providers", arr.toString()).commit()
    }
    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("youai_provider_ai", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("youai_provider_ai", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun encryptKey(plain: String): String {
        if (plain.isBlank()) return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
            "enc:" + Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        }.getOrDefault("")
    }
    private fun decryptKey(stored: String): String {
        if (!stored.startsWith("enc:")) return stored
        return runCatching {
            val bytes = Base64.decode(stored.removePrefix("enc:"), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }.getOrDefault("")
    }
    private fun presets() = mutableListOf(
        AiProvider(1, "Fosta", "https://codex.fosta.app/v1", "", "gpt-6-luna"),
        AiProvider(2, "Relay", "https://codex-relay.codes/v1", "", "glm-5.3-flash-uncensored"),
        AiProvider(3, "Bansos", "https://bansos.gratis/v1", "", "glm-5.4"),
        // v0.4.59 (Bos): preset Orbio, key kosong (saldo Bos $0).
        AiProvider(4, "Orbio", "https://api.orbio.so/api/v1", "", ""),
    )
}

// Teks error dari server/exception tidak boleh memuat key (kalau server
// menggemakan header), jadi key disensor sebelum ditampilkan.
private fun safeText(provider: AiProvider, text: String): String =
    if (provider.apiKey.isBlank()) text else text.replace(provider.apiKey.trim(), "***")

private fun httpJson(provider: AiProvider, path: String, body: JSONObject?): Pair<Int, String> {
    val base = provider.baseUrl.trim().trimEnd('/')
    require(base.startsWith("https://", ignoreCase = true)) { "Base URL wajib https" }
    val conn = URL(base + path).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000; conn.readTimeout = 120000
    conn.setRequestProperty("User-Agent", "Mozilla/5.0")
    if (provider.apiKey.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer " + provider.apiKey.trim())
    if (body != null) {
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
    }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    return code to (stream?.bufferedReader()?.readText() ?: "")
}

// v0.4.59 (Bos, ala OpenCode): fallback berurutan. Mulai dari
// provider pilihan, lanjut ke provider berikutnya yang key-nya
// terisi bila gagal jaringan / 401 / 402 / 403 / 429 / 5xx.
internal fun chatWithFallback(
    providers: List<AiProvider>, start: AiProvider, prompt: String,
): String {
    val ordered = (listOf(start) + providers.filter { it.id != start.id })
        .filter { it.apiKey.isNotBlank() && it.model.isNotBlank() }
    if (ordered.isEmpty()) return "Belum ada provider dengan key + model terisi"
    val errors = mutableListOf<String>()
    for (provider in ordered) {
        try {
            val body = JSONObject().put("model", provider.model)
                .put("messages", JSONArray().put(
                    JSONObject().put("role", "user").put("content", prompt)))
                .put("max_tokens", 50)
            val (code, text) = httpJson(provider, "/chat/completions", body)
            if (code in 200..299) {
                val content = JSONObject(text).getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").optString("content")
                return if (provider.id == start.id) content
                    else "[" + provider.name + "] " + content
            }
            errors += provider.name + " HTTP " + code
            if (code !in listOf(401, 402, 403, 404, 408, 429) && code < 500) break
        } catch (e: Exception) {
            errors += provider.name + ": " + safeText(provider, e.message ?: "gagal")
        }
    }
    return "Semua provider gagal: " + errors.joinToString(" · ")
}

@Composable
fun ProviderAiSection() {
    val context = LocalContext.current
    val p = NfdColors
    val scope = rememberCoroutineScope()
    var providers by remember { mutableStateOf(ProviderAiStore.load(context)) }
    var editing by remember { mutableStateOf<AiProvider?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    // v0.4.57 (Bos): Provider AI lipat, tutup default.
    var sectionOpen by remember { mutableStateOf(false) }

    fun persist(list: List<AiProvider>) { providers = list.toMutableList(); ProviderAiStore.save(context, providers) }

    GlassCard(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { sectionOpen = !sectionOpen },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Provider AI", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = p.ink)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (sectionOpen) {
                        Text("Tambah", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.gold2,
                            modifier = Modifier.clickable { editing = AiProvider(System.currentTimeMillis(), "", "https://", "", "") }.padding(4.dp))
                    }
                    Text(if (sectionOpen) "Tutup" else "Buka", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.gold2,
                        modifier = Modifier.padding(4.dp))
                }
            }
            if (sectionOpen) {
            Text("Key lokal terenkripsi, tidak ikut backup. Urutan = urutan fallback otomatis.", fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft)
            providers.forEachIndexed { index, provider ->
                val expanded = expandedId == provider.id
                Column(Modifier.fillMaxWidth().background(p.field, RoundedCornerShape(12.dp)).clickable { expandedId = if (expanded) null else provider.id }.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "#" + (index + 1) + " " + provider.name.ifBlank { "Tanpa nama" } +
                                if (provider.model.isBlank()) "" else " \u00b7 " + provider.model,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (provider.apiKey.isBlank()) "Key kosong" else "Key terisi",
                            fontFamily = NeueEinstellung, fontSize = 11.5.sp, color = p.inkSoft, maxLines = 1,
                            modifier = Modifier.background(p.glassSoft, RoundedCornerShape(999.dp))
                                .border(1.dp, p.edge, RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (expanded) {
                    Text(provider.baseUrl, fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Edit", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable { editing = provider.copy() }.padding(2.dp))
                        if (index > 0) Text("Naik", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable {
                            val reordered = providers.toMutableList()
                            val item = reordered.removeAt(index); reordered.add(index - 1, item); persist(reordered)
                        }.padding(2.dp))
                        Text("Hapus", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable { if (editing?.id == provider.id) editing = null; persist(providers.filter { it.id != provider.id }) }.padding(2.dp))
                        Text("Tes Koneksi", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable {
                            if (!busy) { busy = true; status = "Tes koneksi " + provider.name + "..."
                                scope.launch { status = withContext(Dispatchers.IO) { runCatching {
                                    val (code, text) = httpJson(provider, "/models", null)
                                    if (code in 200..299) "Koneksi " + provider.name + " OK, " + JSONObject(text).optJSONArray("data")?.length() + " model"
                                    else "Koneksi " + provider.name + " gagal HTTP " + code + ": " + safeText(provider, text).take(80)
                                }.getOrElse { "Koneksi " + provider.name + " gagal: " + safeText(provider, it.message ?: "") } }; busy = false }
                            }
                        }.padding(2.dp))
                        Text("Chat Tes", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable {
                            if (!busy) { busy = true; status = "Chat tes " + provider.name + "..."
                                scope.launch { status = withContext(Dispatchers.IO) {
                                    chatWithFallback(providers, provider, "Balas singkat: jalan")
                                }; busy = false }
                            }
                        }.padding(2.dp))
                    }
                    }
                }
            }
            if (status.isNotBlank()) Text(status.replace(Regex("\\s+"), " "), fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            editing?.let { draft ->
                var name by remember(draft.id) { mutableStateOf(draft.name) }
                var baseUrl by remember(draft.id) { mutableStateOf(draft.baseUrl) }
                var apiKey by remember(draft.id) { mutableStateOf(draft.apiKey) }
                var model by remember(draft.id) { mutableStateOf(draft.model) }
                Column(Modifier.fillMaxWidth().background(p.field, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderField("Nama", name) { name = it }
                    ProviderField("Base URL", baseUrl) { baseUrl = it }
                    ProviderField("API Key", apiKey, password = true) { apiKey = it }
                    ProviderField("Model", model) { model = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Simpan", color = p.gold2, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                            if (!baseUrl.trim().startsWith("https://", ignoreCase = true)) { status = "Base URL wajib https"; return@clickable }
                            val saved = AiProvider(draft.id, name.trim(), baseUrl.trim(), apiKey.trim(), model.trim())
                            persist(if (providers.any { it.id == saved.id }) providers.map { if (it.id == saved.id) saved else it } else providers + saved)
                            editing = null
                        }.padding(2.dp))
                        Text("Batal", color = p.inkSoft, modifier = Modifier.clickable { editing = null }.padding(2.dp))
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun ProviderField(label: String, value: String, password: Boolean = false, onChange: (String) -> Unit) {
    val p = NfdColors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = p.ink, fontSize = 14.sp),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.18f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 9.dp),
        )
    }
}

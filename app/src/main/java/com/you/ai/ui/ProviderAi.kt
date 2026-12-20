package com.you.ai.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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

data class AiProvider(val id: Long, var name: String, var baseUrl: String, var apiKey: String, var model: String)

object ProviderAiStore {
    // Prefs terpisah, sengaja TIDAK masuk BackupManager.PREF_FILES.
    private const val PREFS = "youai_provider_ai_secrets"
    fun load(context: Context): MutableList<AiProvider> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("providers", null)
        if (raw.isNullOrBlank()) return presets()
        return runCatching {
            val arr = JSONArray(raw); MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                AiProvider(o.optLong("id", i.toLong()), o.optString("name"), o.optString("baseUrl"), o.optString("apiKey"), o.optString("model"))
            }
        }.getOrElse { presets() }
    }
    fun save(context: Context, list: List<AiProvider>) {
        val arr = JSONArray(); list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("baseUrl", it.baseUrl).put("apiKey", it.apiKey).put("model", it.model)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("providers", arr.toString()).apply()
    }
    private fun presets() = mutableListOf(
        AiProvider(1, "Fosta", "https://codex.fosta.app/v1", "", "gpt-6-luna"),
        AiProvider(2, "Relay", "https://codex-relay.codes/v1", "", "glm-5.3-flash-uncensored"),
        AiProvider(3, "Bansos", "https://bansos.gratis/v1", "", "glm-5.4"),
    )
}

private fun httpJson(provider: AiProvider, path: String, body: JSONObject?): Pair<Int, String> {
    val base = provider.baseUrl.trim().trimEnd('/')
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

@Composable
fun ProviderAiSection() {
    val context = LocalContext.current
    val p = NfdColors
    val scope = rememberCoroutineScope()
    var providers by remember { mutableStateOf(ProviderAiStore.load(context)) }
    var editing by remember { mutableStateOf<AiProvider?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun persist(list: List<AiProvider>) { providers = list.toMutableList(); ProviderAiStore.save(context, providers) }

    GlassCard(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Provider AI", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = p.ink)
                Text("Tambah", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.gold2,
                    modifier = Modifier.clickable { editing = AiProvider(System.currentTimeMillis(), "", "https://", "", "") }.padding(4.dp))
            }
            Text("Key disimpan lokal, tidak ikut backup.", fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft)
            providers.forEach { provider ->
                Column(Modifier.fillMaxWidth().background(p.field, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(provider.name.ifBlank { "Tanpa nama" }, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = p.ink)
                    Text(provider.baseUrl, fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft)
                    Text("Model: " + provider.model + if (provider.apiKey.isBlank()) "  Key kosong" else "  Key terisi", fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Edit", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable { editing = provider.copy() }.padding(2.dp))
                        Text("Hapus", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable { persist(providers.filter { it.id != provider.id }) }.padding(2.dp))
                        Text("Tes Koneksi", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable {
                            if (!busy) { busy = true; status = "Tes koneksi " + provider.name + "..."
                                scope.launch { status = withContext(Dispatchers.IO) { runCatching {
                                    val (code, text) = httpJson(provider, "/models", null)
                                    if (code in 200..299) "Koneksi " + provider.name + " OK, " + JSONObject(text).optJSONArray("data")?.length() + " model"
                                    else "Koneksi " + provider.name + " gagal HTTP " + code + ": " + text.take(180)
                                }.getOrElse { "Koneksi " + provider.name + " gagal: " + it.message } }; busy = false }
                            }
                        }.padding(2.dp))
                        Text("Chat Tes", color = p.gold2, fontSize = 13.sp, modifier = Modifier.clickable {
                            if (!busy) { busy = true; status = "Chat tes " + provider.name + "..."
                                scope.launch { status = withContext(Dispatchers.IO) { runCatching {
                                    val body = JSONObject().put("model", provider.model)
                                        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Balas singkat: jalan")))
                                        .put("max_tokens", 50)
                                    val (code, text) = httpJson(provider, "/chat/completions", body)
                                    if (code in 200..299) JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
                                    else "Chat " + provider.name + " gagal HTTP " + code + ": " + text.take(220)
                                }.getOrElse { "Chat " + provider.name + " gagal: " + it.message } }; busy = false }
                            }
                        }.padding(2.dp))
                    }
                }
            }
            if (status.isNotBlank()) Text(status, fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink)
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

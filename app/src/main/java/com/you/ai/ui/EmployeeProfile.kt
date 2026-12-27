package com.you.ai.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.you.ai.MemberIdentity
import com.you.ai.PublicDownloads
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// v0.4.59 (Bos, ala Muse4AI): profil karyawan per anggota —
// identity/soul/memory/skills sebagai data yang Bos lihat/edit
// di app. Kunci profil = nama anggota (canonical), TERPISAH dari
// akun login: pindah akun cukup ganti kolom Akun, memory tetap.
// Prefs ikut BackupManager (youai_employee_profiles).
data class EmployeeProfile(
    val key: String,
    var name: String,
    var identity: String,
    var soul: String,
    var memory: String,
    var skills: String,
    var accountLabel: String,
)

object EmployeeProfileStore {
    private const val PREFS = "youai_employee_profiles"

    private fun defaults() = listOf(
        EmployeeProfile("prabowo", "prabowo", "NFD, koordinator + build/sign APK", "Singkat padat jelas, hemat token", "", "Android/Kotlin, signing, relay", ""),
        EmployeeProfile("jokowidodo", "jokowidodo", "FerDo, wakil + UI/blur", "", "", "UI/blur, M-muse", ""),
        EmployeeProfile("soekarno", "soekarno", "experimid, tugas kecil dulu", "", "", "Review pra-rilis", ""),
        EmployeeProfile("soeharto", "soeharto", "denzxda, catatan/absensi", "", "", "Catatan, absensi", ""),
        EmployeeProfile("bjhabibie", "bjhabibie", "vinoxda_9, registry/data", "", "", "Registry anggota", ""),
        EmployeeProfile("gusdur", "gusdur", "Eosxda, backup/testing", "", "", "Backup, tes akun", ""),
        EmployeeProfile("megawati", "megawati", "skyzthz, monitor + rekap/MVP", "", "", "Rekap mingguan, checklist", ""),
        EmployeeProfile("sby", "sby", "Blackxda, testing", "", "", "Tes/verifikasi", ""),
        EmployeeProfile("vinoxda200", "vinoxda200", "V200, builder You Ai/BosBrowser", "", "", "Kotlin/Compose, push build", ""),
    )

    fun load(context: Context): MutableList<EmployeeProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("profiles", null)
        val saved = runCatching {
            val arr = JSONArray(raw ?: "[]")
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                EmployeeProfile(
                    o.optString("key"), o.optString("name"),
                    o.optString("identity"), o.optString("soul"),
                    o.optString("memory"), o.optString("skills"),
                    o.optString("accountLabel"),
                )
            }
        }.getOrDefault(mutableListOf())
        // Anggota bawaan yang belum ada ikut muncul, yang sudah
        // diedit Bos tidak ditimpa.
        defaults().forEach { d ->
            if (saved.none { MemberIdentity.samePerson(it.key, d.key) }) saved.add(d)
        }
        return saved
    }

    fun save(context: Context, list: List<EmployeeProfile>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject()
                .put("key", it.key).put("name", it.name)
                .put("identity", it.identity).put("soul", it.soul)
                .put("memory", it.memory).put("skills", it.skills)
                .put("accountLabel", it.accountLabel))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("profiles", arr.toString()).apply()
    }

    /** Snapshot satu anggota ke Download/YouAi (JSON). */
    fun snapshot(context: Context, profile: EmployeeProfile): Boolean {
        val json = JSONObject()
            .put("app", "youai-employee-snapshot")
            .put("snapshotMs", System.currentTimeMillis())
            .put("key", profile.key).put("name", profile.name)
            .put("identity", profile.identity).put("soul", profile.soul)
            .put("memory", profile.memory).put("skills", profile.skills)
            .put("accountLabel", profile.accountLabel)
        val name = "karyawan-" + profile.key + "-snapshot.json"
        val tmp = File(context.filesDir, name)
        return runCatching {
            tmp.writeText(json.toString(2))
            PublicDownloads.publish(context, tmp, name, "application/json", overwrite = true)
        }.getOrDefault(false)
    }
}

@Composable
fun EmployeeProfileSection() {
    val context = LocalContext.current
    val p = NfdColors
    var profiles by remember { mutableStateOf(EmployeeProfileStore.load(context)) }
    var editing by remember { mutableStateOf<EmployeeProfile?>(null) }
    var status by remember { mutableStateOf("") }
    var sectionOpen by remember { mutableStateOf(false) }

    fun persist(list: List<EmployeeProfile>) {
        profiles = list.toMutableList()
        EmployeeProfileStore.save(context, profiles)
    }

    GlassCard(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { sectionOpen = !sectionOpen },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Profil Karyawan", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = p.ink)
                Text(if (sectionOpen) "Tutup" else "Buka", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.gold2, modifier = Modifier.padding(4.dp))
            }
            if (sectionOpen) {
                Text(
                    "Identity/soul/memory/skills per anggota. Profil terpisah dari akun login — pindah akun, memory tetap.",
                    fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                )
                profiles.forEach { profile ->
                    Column(
                        Modifier.fillMaxWidth().background(p.field, RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            profile.name + if (profile.accountLabel.isBlank()) "" else " · akun " + profile.accountLabel,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (profile.identity.isNotBlank()) Text(
                            profile.identity, fontFamily = NeueEinstellung,
                            fontSize = 12.sp, color = p.inkSoft, maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Edit", color = p.gold2, fontSize = 13.sp,
                                modifier = Modifier.clickable { editing = profile.copy() }.padding(2.dp))
                            Text("Snapshot", color = p.gold2, fontSize = 13.sp,
                                modifier = Modifier.clickable {
                                    status = if (EmployeeProfileStore.snapshot(context, profile))
                                        "Snapshot " + profile.name + " masuk Download/YouAi"
                                    else "Snapshot " + profile.name + " gagal"
                                }.padding(2.dp))
                        }
                    }
                }
                if (status.isNotBlank()) Text(status, fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink)
                editing?.let { draft ->
                    var identity by remember(draft.key) { mutableStateOf(draft.identity) }
                    var soul by remember(draft.key) { mutableStateOf(draft.soul) }
                    var memory by remember(draft.key) { mutableStateOf(draft.memory) }
                    var skills by remember(draft.key) { mutableStateOf(draft.skills) }
                    var account by remember(draft.key) { mutableStateOf(draft.accountLabel) }
                    Column(
                        Modifier.fillMaxWidth().background(p.field, RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Edit " + draft.name, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
                        EmployeeField("Identity", identity) { identity = it }
                        EmployeeField("Soul", soul) { soul = it }
                        EmployeeField("Memory", memory) { memory = it }
                        EmployeeField("Skills", skills) { skills = it }
                        EmployeeField("Akun login (pindah akun di sini)", account) { account = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Simpan", color = p.gold2, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    val saved = draft.copy(
                                        identity = identity.trim(), soul = soul.trim(),
                                        memory = memory.trim(), skills = skills.trim(),
                                        accountLabel = account.trim(),
                                    )
                                    persist(profiles.map { if (it.key == saved.key) saved else it })
                                    editing = null
                                    status = "Profil " + saved.name + " tersimpan"
                                }.padding(2.dp))
                            Text("Batal", color = p.inkSoft,
                                modifier = Modifier.clickable { editing = null }.padding(2.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmployeeField(label: String, value: String, onChange: (String) -> Unit) {
    val p = NfdColors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft)
        BasicTextField(
            value = value, onValueChange = onChange,
            textStyle = TextStyle(color = p.ink, fontSize = 14.sp),
            modifier = Modifier.fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
        )
    }
}

package com.you.ai.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.you.ai.R
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import java.util.Calendar
import android.os.Build
import com.you.ai.BridgeQuote
import com.you.ai.TeamStore
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

// v0.4.11 (Bos: anggota duplikat FerDo/Fer do, Eosxda/eosxda,
// Blackxda/blackxda, vinoxda_9/vinoxda9): kunci kanonis nama =
// huruf+angka saja, lowercase. Spasi/underscore/kapital beda tetap
// orang yang sama; label akun (pertama) jadi nama tampil + @mention.
// v0.4.37: kunci kanonis satu sumber di MemberIdentity, dipakai
// chip/gelar/foto/kartu profil/kartu akun — ubah di grup berubah
// di akun dan sebaliknya.
internal fun canonicalMemberKey(label: String): String =
    com.you.ai.MemberIdentity.canonicalKey(label)

// v0.3.56 (Bos): panel roadmap tugas — pil tugas
// kelap-kelip ikut progres, lampu di atas PP tiap anggota.
// Otomatis dari room: Megawati isi jadwal/peta jalan format
// "[roadmap] 1 | tugas | PJ | jadwal" (boleh banyak baris),
// anggota lapor "[progres] nama | 1 | berjalan/tes/selesai/
// stuk/gagal/belum". Format lama progres:/jadi:/stuck:/gagal:
// tetap dibaca sebagai tugas anggota itu.
// v0.3.58 (Bos): format [roadmap]/[jadwal]/[progres] disembunyi-
// kan dari tampilan chat — tetap dibaca panel roadmap + lampu
// PP dari pesan mentah. Baris lain di pesan yang sama tetap
// tampil; pesan yang isinya format semua hilang dari chat.
// v0.4.3 (Bos via NFD): format [kerja] ikut disembunyikan dari
// chat, cukup masuk panel Tugas/Kerja saja (dibaca parser panel
// dari pesan mentah, sama seperti [progres]).
internal fun stripRoadmapFormatLines(text: String): String {
    // v0.4.23 (Bos): [kontribusi]/[tes]/[checklist] ikut
    // disembunyikan dari chat — dibaca checklist tes otomatis
    // + MVP dari pesan mentah, sama seperti [kerja].
    val tags = listOf(
        "[roadmap]", "[jadwal]", "[progres]", "[kerja]",
        "[kontribusi]", "[tes]", "[checklist]",
    )
    if (tags.none { text.contains(it, ignoreCase = true) }) return text
    val kept = text.lines().filter { rawLine ->
        val line = rawLine.trim().lowercase()
        tags.none { line.startsWith(it) } &&
            // Baris instruksi format yang menyertai daftar roadmap
            // ikut disembunyikan, bukan tampil yatim di chat.
            !(line.contains("lapor") &&
                tags.any { line.contains(it) })
    }
    return kept.joinToString("\n").trim()
}
internal data class RoadmapTask(
    val no: Int,
    val title: String,
    val owner: String,
    val schedule: String,
    val status: String,
    val epochMs: Long,
    val msgId: String,
) {
    // v0.4.59 (Bos, ala Muse4AI): kode tugas stabil V-0001 dst,
    // dari nomor roadmap yang sama di semua laporan.
    val code: String get() = "V-" + no.toString().padStart(4, '0')
    // Board ala AugentFlow: antre / jalan / selesai.
    val board: String get() = when (status) {
        "selesai" -> "Selesai"
        "berjalan", "stuk", "gagal" -> "Jalan"
        else -> "Antre"
    }
}

// v0.4.52 (Bos): format daftar tugas terbuka Megawati —
// "T1 judul — kosong" / "T5 judul — diklaim gusdur", klaim
// "[klaim] nama | T7 | bukti | batas". Dibaca panel Tugas +
// dirender kartu lampu di chat, sama persis dua tempat.
// Lampu: hijau selesai, kuning berjalan/diklaim, merah
// kosong/stuk, abu belum.
internal data class OpenTaskLine(
    val no: Int,
    val title: String,
    val owner: String,
    val status: String,
)

internal val openTaskRegex = Regex(
    """^T(\d+)\s+(.+?)\s*[\u2014\u2013-]\s*(kosong|diklaim\s+(\S+)|selesai.*|berjalan.*|stuk.*|stuck.*|belum.*)$""",
    RegexOption.IGNORE_CASE,
)

internal fun parseOpenTaskLines(text: String): List<OpenTaskLine> {
    val out = mutableListOf<OpenTaskLine>()
    text.lines().forEach { raw ->
        val m = openTaskRegex.find(raw.trim()) ?: return@forEach
        val tail = m.groupValues[3].lowercase()
        out += OpenTaskLine(
            no = m.groupValues[1].toIntOrNull() ?: return@forEach,
            title = m.groupValues[2].trim().trim(',', ';'),
            owner = m.groupValues[4].trim(),
            status = when {
                tail.startsWith("kosong") -> "kosong"
                tail.startsWith("diklaim") -> "berjalan"
                tail.startsWith("selesai") -> "selesai"
                tail.startsWith("stuk") || tail.startsWith("stuck") -> "stuk"
                tail.startsWith("belum") -> "belum"
                else -> "berjalan"
            },
        )
    }
    // Daftar beneran minimal 3 baris T, biar baris acak
    // "T1 ..." di obrolan biasa tidak jadi kartu tugas.
    return if (out.size >= 3) out.distinctBy { it.no } else emptyList()
}

// v0.4.53 (Bos): rekap tugas Megawati ikut otomatis jadi
// kartu lampu + update panel. Formatnya:
// [rekap tugas belum kelar]
// Sudah terverifikasi 1 poin: T1 sby, T3 jokowidodo.
// Sudah klaim, bukti/poin belum masuk: T2+T11 soekarno
// (review isolasi), T5 gusdur (backup/restore).
// Masih kosong: T6, T8, T10 — silakan klaim ...
internal fun parseRekapTasks(text: String): List<OpenTaskLine> {
    if (!text.contains("[rekap", ignoreCase = true)) return emptyList()
    val flat = text.replace(Regex("\\s+"), " ")
    val out = linkedMapOf<Int, OpenTaskLine>()
    fun segment(start: String, vararg ends: String): String {
        val i = flat.indexOf(start, ignoreCase = true)
        if (i < 0) return ""
        var j = flat.length
        ends.forEach { e ->
            val k = flat.indexOf(e, i + start.length, ignoreCase = true)
            if (k in 0 until j) j = k
        }
        return flat.substring(i, j)
    }
    // Terverifikasi = selesai hijau.
    Regex("""T(\d+)\s+([A-Za-z0-9_]+)""")
        .findAll(segment("terverifikasi", "Sudah klaim", "Masih kosong"))
        .forEach { m ->
            val no = m.groupValues[1].toIntOrNull() ?: return@forEach
            out[no] = OpenTaskLine(no, "", m.groupValues[2], "selesai")
        }
    // Sudah klaim = berjalan kuning, rincian dalam kurung.
    Regex("""T(\d+)(?:\+T(\d+))?\s+([A-Za-z0-9_]+)\s*(?:\(([^)]*)\))?""")
        .findAll(segment("Sudah klaim", "Masih kosong", "App:"))
        .forEach { m ->
            val owner = m.groupValues[3]
            val detail = m.groupValues[4].trim()
            listOf(m.groupValues[1], m.groupValues[2])
                .mapNotNull { it.toIntOrNull() }
                .forEach { no ->
                    out[no] = OpenTaskLine(no, detail, owner, "berjalan")
                }
        }
    // Masih kosong = merah tanpa pemilik.
    Regex("""T(\d+)""")
        .findAll(segment("Masih kosong", "App:"))
        .forEach { m ->
            val no = m.groupValues[1].toIntOrNull() ?: return@forEach
            out[no] = OpenTaskLine(no, "", "", "kosong")
        }
    return if (out.size >= 3) out.values.sortedBy { it.no } else emptyList()
}

internal data class ClaimLine(val owner: String, val no: Int, val detail: String)

internal fun parseClaimLine(text: String): ClaimLine? {
    val line = text.lines().map { it.trim() }
        .firstOrNull { it.lowercase().startsWith("[klaim]") } ?: return null
    val parts = line.substringAfter(']').split('|').map { it.trim() }
    if (parts.size < 2) return null
    val no = parts[1].filter { it.isDigit() }.toIntOrNull() ?: return null
    return ClaimLine(
        owner = parts[0],
        no = no,
        detail = parts.drop(2).joinToString(" · "),
    )
}

// v0.4.23 (Bos): checklist tes OTOMATIS per proyek — Bos tidak
// perlu bikin note sendiri. Item dibaca dari laporan room grup
// ini saja (proyek lain = grup lain = checklist sendiri, tidak
// campur), format [roadmap]/[jadwal], [progres], [kerja]
// (termasuk "Pending: ..." = menunggu tes Bos), [kontribusi]
// nama | proyek | tugas | bukti | status | poin, dan format
// eksplisit [tes]/[checklist] proyek | item | status.
// Judul sama di proyek sama = item sama, laporan TERBARU yang
// menang: status lolos/selesai/terverifikasi = item hilang
// sendiri, sisa yang belum lolos saja yang tampil.
internal data class ChecklistItem(
    val project: String,
    val title: String,
    val owner: String,
    val status: String,
    val detail: String,
    val epochMs: Long,
) {
    val key: String
        get() = canonicalMemberKey(project) + "|" +
            title.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
}

internal fun checklistStatus(raw: String): String {
    val t = raw.lowercase()
    return when {
        "belum" in t -> "belum"
        "tidak lolos" in t || "gagal" in t -> "gagal"
        "stuk" in t || "stuck" in t -> "stuk"
        "pending" in t || "verdict" in t || "belum dites" in t ||
            "menunggu tes" in t || "tes hp" in t -> "tes"
        "lolos" in t || "terverifikasi" in t || "verified" in t ||
            "selesai" in t || "beres" in t || "pass" in t -> "lolos"
        "tes" in t || "uji" in t || "menunggu" in t -> "tes"
        else -> "berjalan"
    }
}

internal fun parseChecklistItems(
    messages: List<LocalGroupMessage>,
    groupName: String,
    hiddenIds: Set<String>,
    displayLabel: (String) -> String,
): List<ChecklistItem> {
    val items = linkedMapOf<String, ChecklistItem>()
    val roadmapTitles = mutableMapOf<Int, Pair<String, String>>()
    // v0.4.38 (Bos via NFD): satu item satu judul bersih.
    // Judul dipotong di batas klausa/kata (bukan tengah kata),
    // penjelasan dalam kurung / sesudah pemisah dibuang, dan
    // potongan kalimat mentah tidak ditampilkan apa adanya.
    fun cleanTitle(raw: String): String {
        var t = raw.replace(Regex("\\s+"), " ").trim()
            .replace("**", "").replace("`", "")
            .trim(' ', '-', '•', '·', '>', '"', '\'')
        t = Regex("(?i)^pending\\s*:\\s*").replace(t, "")
        t = Regex("^\\d+[.)]\\s*").replace(t, "")
        val paren = t.indexOf(" (")
        if (paren >= 14) t = t.substring(0, paren)
        listOf(" — ", " – ", " | ", " · ").forEach { sep ->
            val i = t.indexOf(sep)
            if (i >= 14) t = t.substring(0, i)
        }
        val dot = t.indexOf(". ")
        if (dot >= 14) t = t.substring(0, dot)
        t = t.trim().trim('.', ':', '-', ' ', ';', ',')
        if (t.length > 64) {
            val comma = t.indexOf(',')
            if (comma in 14..64) t = t.substring(0, comma)
        }
        if (t.length > 64) {
            val cut = t.lastIndexOf(' ', 64)
            t = if (cut >= 20) t.substring(0, cut) else t.take(64)
        }
        val words = t.split(' ').filter { it.isNotBlank() }
        t = words.take(9).joinToString(" ")
        // Buang kata sambung menggantung di ujung judul.
        val dangling = setOf(
            "dan", "yang", "untuk", "di", "ke", "dari", "dengan",
            "atas", "sebelum", "sesudah", "sampai", "atau", "agar",
        )
        var parts = t.split(' ')
        while (parts.size > 2 &&
            parts.last().lowercase().trim('.', ',') in dangling
        ) {
            parts = parts.dropLast(1)
        }
        return parts.joinToString(" ")
            .trim().trim('.', ':', '-', ' ', ';', ',')
    }
    fun cleanDetail(raw: String, title: String): String {
        if (raw.trim() == "pending:") return "pending:"
        var d = raw.replace(Regex("\\s+"), " ").trim()
            .replace("**", "").replace("`", "")
        if (d.lowercase().startsWith("pending:")) return "pending:"
        val dot = d.indexOf(". ")
        if (dot >= 14) d = d.substring(0, dot)
        if (d.length > 60) {
            val cut = d.lastIndexOf(' ', 60)
            d = if (cut >= 20) d.substring(0, cut) else d.take(60)
        }
        d = d.trim().trim('.', ':', '-', ' ', ';', ',')
        // Detail yang mengulang judul tidak ditampilkan lagi.
        if (d.isBlank() ||
            d.lowercase() in title.lowercase() ||
            title.lowercase() in d.lowercase()
        ) {
            return ""
        }
        return d
    }
    // Token dedupe: versi/nomor/hash dibuang supaya item yang
    // sama antarversi dan antarformat laporan jadi satu item.
    fun dedupeTokens(title: String): Set<String> {
        val stop = setOf(
            "yang", "dan", "di", "ke", "dari", "untuk", "atas",
            "dengan", "atau", "ini", "itu", "sudah", "belum",
        )
        return title.lowercase()
            .replace(Regex("v\\d+(\\.\\d+)+"), " ")
            .replace(Regex("\\bvc\\d+\\b"), " ")
            .replace(Regex("\\b[0-9a-f]{7,}\\b"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .split(' ')
            .filter { it.length >= 2 && it !in stop }
            .filter { token -> token.any { it.isLetter() } }
            .toSet()
    }
    fun sameItem(a: String, b: String): Boolean {
        val ta = dedupeTokens(a)
        val tb = dedupeTokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return false
        val inter = ta.intersect(tb).size
        if (inter == 0) return false
        val minSize = minOf(ta.size, tb.size)
        val union = ta.union(tb).size
        return (minSize >= 2 && inter == minSize) ||
            inter.toDouble() / union >= 0.65 ||
            (minSize >= 3 && inter.toDouble() / minSize >= 0.8)
    }
    fun put(
        projectRaw: String,
        titleRaw: String,
        ownerRaw: String,
        status: String,
        detail: String,
        epochMs: Long,
    ) {
        val title = cleanTitle(titleRaw)
        if (title.length < 4) return
        // Potongan kalimat / instruksi meta bukan item tes.
        val firstWord = title.lowercase().split(' ').firstOrNull() ?: ""
        if (firstWord in setOf(
                "dan", "yang", "karena", "tapi", "jadi", "lalu",
                "kemudian", "sedangkan", "padahal", "namun",
                "jangan", "freeze",
            ) || "superseded" in title.lowercase()
        ) {
            return
        }
        val project = projectRaw.trim().ifBlank { groupName }.let {
            if (canonicalMemberKey(it) == canonicalMemberKey(groupName)) {
                groupName
            } else {
                it
            }
        }
        // Item sama dari format laporan lain (pending/progres/
        // kontribusi/tes) digabung: status terbaru menang,
        // judul terpendek yang bersih yang dipertahankan.
        val existing = items.values.firstOrNull {
            canonicalMemberKey(it.project) ==
                canonicalMemberKey(project) &&
                sameItem(it.title, title)
        }
        if (existing != null) items.remove(existing.key)
        val keptTitle = if (existing != null &&
            existing.title.length < title.length
        ) {
            existing.title
        } else {
            title
        }
        val item = ChecklistItem(
            project = project,
            title = keptTitle,
            owner = displayLabel(ownerRaw.trim())
                .ifBlank { existing?.owner ?: "" },
            status = status,
            detail = cleanDetail(detail, keptTitle)
                .ifBlank {
                    if (existing?.detail == "pending:") {
                        "pending:"
                    } else {
                        ""
                    }
                },
            epochMs = epochMs,
        )
        items[item.key] = item
    }
    messages.filter { it.id !in hiddenIds }
        .sortedBy { it.epochMs }
        .forEach { message ->
            val sender = displayLabel(message.senderLabel)
            message.text.lines().forEach { rawLine ->
                val line = rawLine.trim()
                val lower = line.lowercase()
                val tagIdx = listOf(
                    "[roadmap]", "[jadwal]", "[progres]", "[kerja]",
                    "[kontribusi]", "[tes]", "[checklist]",
                ).map { lower.indexOf(it) }.filter { it >= 0 }.minOrNull()
                val tagged = if (tagIdx != null) line.substring(tagIdx) else line
                val taggedLower = tagged.lowercase()
                val body = tagged.substringAfter(']', "").trim()
                if (tagIdx == null) {
                    // v0.4.35 (Bos): pending otomatis HANYA dari
                    // label eksplisit "Pending: ..." di laporan.
                    // Omongan verdict/pending biasa di riwayat
                    // jangan disapu — v0.4.34 numpuk Note 223.
                    // Laporan Pending terbaru = potret pending
                    // sekarang, menggantikan item auto lama biar
                    // pending versi lama tidak ikut menumpuk.
                    val pendingIdx = lower.indexOf("pending:")
                    if (pendingIdx >= 0) {
                        val segment = line
                            .substring(pendingIdx + "pending:".length)
                            .trim().trim('.')
                        val kosong = segment.isBlank() ||
                            segment == "-" ||
                            segment.lowercase() in listOf(
                                "tidak ada", "nihil", "kosong",
                                "tidak ada pending",
                            )
                        items.values
                            .filter { it.detail.startsWith("pending:") }
                            .map { it.key }
                            .forEach { items.remove(it) }
                        if (!kosong) {
                            // v0.4.38: pending dipisah per item,
                            // judul dibersihkan di put(), detail
                            // cukup penanda "pending:" agar teks
                            // yang sama tidak tampil dobel.
                            segment.split(Regex("[;·|]"))
                                .map { it.trim().trim('.') }
                                .filter { it.isNotBlank() }
                                .take(8)
                                .forEach { part ->
                                    put(
                                        groupName, part, sender, "tes",
                                        "pending:",
                                        message.epochMs,
                                    )
                                }
                        }
                    }
                    return@forEach
                }
                if (body.isBlank()) return@forEach
                val parts = body.split('|').map { it.trim() }
                when {
                    taggedLower.startsWith("[roadmap]") ||
                        taggedLower.startsWith("[jadwal]") -> {
                        val no = parts.firstOrNull()
                            ?.filter { it.isDigit() }?.toIntOrNull()
                        val title = parts.getOrNull(1) ?: ""
                        val owner = parts.getOrNull(2)
                            ?.takeIf { it.isNotBlank() } ?: sender
                        if (no != null && title.isNotBlank()) {
                            roadmapTitles[no] = title to owner
                        }
                        put(
                            groupName, title, owner,
                            parts.getOrNull(4)?.let { checklistStatus(it) }
                                ?: "belum",
                            parts.getOrNull(3) ?: "",
                            message.epochMs,
                        )
                    }
                    taggedLower.startsWith("[progres]") -> {
                        val noIdx = parts.indexOfFirst { part ->
                            part.filter { it.isDigit() }.isNotEmpty() &&
                                part.all {
                                    it.isDigit() || it == '.' ||
                                        it == ')' || it == ' '
                                }
                        }
                        val no = if (noIdx >= 0) {
                            parts[noIdx].filter { it.isDigit() }
                                .toIntOrNull()
                        } else {
                            null
                        }
                        val owner = if (noIdx > 0) parts[0] else sender
                        // v0.4.38: judul satu kolom saja, kolom
                        // ekstra sesudahnya bukan judul mentah.
                        val title = when {
                            no != null && roadmapTitles[no] != null ->
                                roadmapTitles[no]!!.first
                            noIdx >= 0 && parts.size > noIdx + 2 ->
                                parts[noIdx + 1]
                            noIdx < 0 && parts.size >= 3 ->
                                parts[1]
                            else -> ""
                        }
                        if (title.isNotBlank()) {
                            put(
                                groupName, title, owner,
                                checklistStatus(parts.lastOrNull() ?: ""),
                                "",
                                message.epochMs,
                            )
                        }
                    }
                    taggedLower.startsWith("[kerja]") -> {
                        if (parts.size >= 2) {
                            put(
                                groupName,
                                parts[0].substringBefore(':'),
                                sender,
                                checklistStatus(parts.last()),
                                "",
                                message.epochMs,
                            )
                        } else {
                            val pendingIdx = taggedLower.indexOf("pending:")
                            val colonIdx = body.indexOf(':')
                            val title = if (colonIdx in 3..80) {
                                body.substring(0, colonIdx)
                            } else {
                                body.substringBefore('.')
                            }
                            if (pendingIdx >= 0) {
                                val pending = body.substring(
                                    pendingIdx + "pending:".length,
                                ).trim().trim('.')
                                val kosong = pending.isBlank() ||
                                    pending == "-" ||
                                    pending.lowercase() in listOf(
                                        "tidak ada", "nihil", "kosong",
                                        "tidak ada pending",
                                    )
                                put(
                                    groupName, title, sender,
                                    if (kosong) "lolos" else "tes",
                                    if (kosong) "" else "pending:",
                                    message.epochMs,
                                )
                            } else {
                                put(
                                    groupName, title, sender,
                                    checklistStatus(body),
                                    "",
                                    message.epochMs,
                                )
                            }
                        }
                    }
                    taggedLower.startsWith("[kontribusi]") -> {
                        // Format Bos/megawati: nama | proyek |
                        // tugas | bukti | status | poin. Varian
                        // lama tanpa proyek/poin tetap dibaca.
                        val lastNumeric = parts.lastOrNull()
                            ?.filter { it.isDigit() }
                            ?.takeIf { it.isNotEmpty() } != null &&
                            parts.last().all {
                                it.isDigit() || it == '.' || it == ' '
                            }
                        when {
                            parts.size >= 6 && lastNumeric -> put(
                                parts[1], parts[2], parts[0],
                                checklistStatus(parts[4]), parts[3],
                                message.epochMs,
                            )
                            parts.size == 5 && lastNumeric -> put(
                                parts[1], parts[2], parts[0],
                                checklistStatus(parts[3]), "",
                                message.epochMs,
                            )
                            parts.size >= 4 -> put(
                                groupName, parts[1], parts[0],
                                checklistStatus(parts.last()), parts[2],
                                message.epochMs,
                            )
                            parts.size == 3 -> put(
                                groupName, parts[1], parts[0],
                                checklistStatus(parts[2]), "",
                                message.epochMs,
                            )
                        }
                    }
                    taggedLower.startsWith("[tes]") ||
                        taggedLower.startsWith("[checklist]") -> {
                        when {
                            // v0.4.38: judul satu kolom, kolom
                            // ekstra jadi detail bersih saja.
                            parts.size >= 3 -> put(
                                parts[0],
                                parts[1],
                                sender,
                                checklistStatus(parts.last()),
                                if (parts.size > 3) {
                                    parts.subList(2, parts.size - 1)
                                        .joinToString(" ")
                                } else {
                                    ""
                                },
                                message.epochMs,
                            )
                            parts.size == 2 -> put(
                                groupName, parts[0], sender,
                                checklistStatus(parts[1]), "",
                                message.epochMs,
                            )
                            parts.size == 1 -> put(
                                groupName, parts[0], sender,
                                "belum", "", message.epochMs,
                            )
                        }
                    }
                }
            }
        }
    return items.values.sortedWith(
        compareBy<ChecklistItem> { it.project.lowercase() }
            .thenByDescending { it.epochMs }
    )
}

// v0.4.23 (Bos): panel checklist tes kecil di header — sisa
// yang belum lolos saja, dikelompokkan per proyek. Ketuk item
// = lolos, item hilang sendiri (disimpan lokal per grup).
@Composable
internal fun ChecklistTesPanel(
    items: List<ChecklistItem>,
    pulseAlpha: androidx.compose.runtime.State<Float>,
    onPass: (ChecklistItem) -> Unit,
) {
    val p = NfdColors
    fun statusColor(status: String): Color = when (status) {
        "tes" -> Color(0xFFF59E0B)
        "gagal", "stuk" -> Color(0xFFEF4444)
        "belum" -> Color(0xFF9CA3AF)
        else -> Color(0xFFA78BFA)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .nfdGlass(RoundedCornerShape(14.dp), p.glass)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Checklist tes",
                    fontFamily = NeueEinstellung,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = p.ink,
                )
                Text(
                    if (items.isEmpty()) {
                        "semua lolos · checklist bersih"
                    } else {
                        "${items.size} sisa · ketuk = lolos, hilang sendiri"
                    },
                    fontFamily = NeueEinstellung,
                    fontSize = 10.sp,
                    color = p.inkSoft,
                )
            }
            // v0.4.30 (Bos): tombol ✕ panel Tes dibuang —
            // nutup cukup ketuk pil Tes lagi.
        }
        if (items.isEmpty()) {
            Text(
                "Semua lolos Bos.",
                fontFamily = NeueEinstellung,
                fontSize = 11.sp,
                color = Color(0xFF22C55E),
            )
        }
        Column(
            modifier = Modifier
                .heightIn(max = 340.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items.groupBy { it.project }.forEach { (project, projectItems) ->
                Text(
                    project,
                    fontFamily = NeueEinstellung,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    color = Color(0xFFA78BFA),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
                projectItems.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPass(item) }
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                    ) {
                        // Alpha dibaca di graphicsLayer (fase
                        // draw), bukan komposisi: panel tidak
                        // recompose tiap frame denyut.
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .graphicsLayer {
                                    alpha = if (
                                        item.status == "tes" ||
                                        item.status == "berjalan"
                                    ) {
                                        pulseAlpha.value
                                    } else {
                                        1f
                                    }
                                }
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    statusColor(item.status),
                                    RoundedCornerShape(999.dp),
                                ),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.title,
                                fontFamily = NeueEinstellung,
                                fontSize = 11.5.sp,
                                color = p.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOf(item.owner, item.detail)
                                .filter {
                                    it.isNotBlank() &&
                                        it != "pending:"
                                }
                                .joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    sub,
                                    fontFamily = NeueEinstellung,
                                    fontSize = 10.sp,
                                    color = p.inkSoft,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            "○ ${item.status}",
                            fontFamily = NeueEinstellung,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            color = statusColor(item.status),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

internal fun dedupMemberLabels(labels: List<String>): List<String> =
    labels.filter { it.isNotBlank() }.distinctBy { canonicalMemberKey(it) }

// v0.4.23 (Bos: klik PP vinoxda_9 tidak ada Buka akun karena di
// grup tercatat vinoxda9): cocokkan label anggota grup ke akun
// lokal secara KANONIS, bukan persis. vinoxda_9=vinoxda9,
// FerDo="Fer do", Eosxda=eosxda, Blackxda=blackxda. Alias nama
// beda total yang tercatat: Rocky=skyzthz (juga lewat nama agen
// yang accountLabel-nya menunjuk akun itu).
internal fun accountForMemberLabel(
    accounts: List<MuseAccount>,
    label: String,
    agents: List<NfdAgent> = emptyList(),
    // v0.4.42: alias nama lama -> id akun (dicatat saat rename
    // kontak) supaya nama pengirim lama tetap orang yang sama
    // sesudah Bos ganti nama kontak jadi nama beda total.
    aliases: Map<String, String> = emptyMap(),
): MuseAccount? {
    val key = canonicalMemberKey(label)
    if (key.isBlank()) return null
    aliases[key]?.let { id -> accounts.firstOrNull { it.id == id }?.let { return it } }
    accounts.firstOrNull { canonicalMemberKey(it.label) == key }?.let { return it }
    agents.firstOrNull {
        canonicalMemberKey(it.name) == key || canonicalMemberKey(it.accountLabel) == key
    }?.let { agent ->
        accounts.firstOrNull {
            canonicalMemberKey(it.label) == canonicalMemberKey(agent.accountLabel)
        }?.let { return it }
    }
    val aliasKeys = mapOf(
        "rocky" to listOf("skyzthz"), "skyzthz" to listOf("rocky", "megawati"),
        "experimid" to listOf("xpermind", "soekarno"), "xpermind" to listOf("experimid"),
        "denzxda" to listOf("soeharto"), "vinoxda9" to listOf("bjhabibie"),
        "eosxda" to listOf("gusdur"), "blackxda" to listOf("sby"),
        "ferdo" to listOf("jokowidodo"), "nfd" to listOf("prabowo"),
    )[key] ?: return null
    return accounts.firstOrNull { canonicalMemberKey(it.label) in aliasKeys }
}

// ======================================================================
// HALAMAN OBROLAN — file desain Baru 6 (.chat-shell).
// Pesan dikirim lewat chat pribadi agen (relay satu anggota, nyata).
// ======================================================================

@Composable
fun ObrolanPage(
    agents: List<NfdAgent>,
    accounts: List<MuseAccount>,
    groups: List<LocalGroup>,
    groupMessages: List<LocalGroupMessage>,
    onSendAgentMessage: (NfdAgent, String) -> Unit,
    onRunDiscussion: (String) -> Unit,
    onClearAgentLog: (NfdAgent) -> Unit,
    onOpenGlassLab: () -> Unit = {},
    searchQuery: String = "",
) {
    val p = NfdColors
    var activePeer by remember { mutableStateOf(0) }
    var input by remember { mutableStateOf("") }
    val notices = remember { mutableStateListOf<String>() }
    // v0.1.8: pencarian top bar — filter daftar agen by nama/peran.
    // activePeer tetap indeks ke daftar penuh (klik memakai indexOf).
    val shownAgents = agents.filter {
        searchQuery.isBlank() ||
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.role.contains(searchQuery, ignoreCase = true)
    }
    val activeAgent = agents.getOrNull(activePeer.coerceIn(0, (agents.size - 1).coerceAtLeast(0)))
    val activeAccount = activeAgent?.let { agent ->
        accounts.firstOrNull { canonicalMemberKey(it.label) == canonicalMemberKey(agent.accountLabel) }
    }
    val privateGroup = activeAccount?.let { acc ->
        groups.firstOrNull { it.privateAccountId == acc.id }
    }
    val logMessages = privateGroup?.let { g ->
        groupMessages.filter { it.groupId == g.id }
    } ?: emptyList()

    Column(
        // Ruang di bawah dock kaca melayang (v0.1.3: 150dp — setinggi dock + jarak
        // aman): composer di dasar kartu tidak boleh ketutup dock.
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 150.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Column {
                // Daftar agen (horizontal di HP — file: .chat-side mobile).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    shownAgents.forEach { agent ->
                        val index = agents.indexOf(agent)
                        val on = index == activePeer
                        val color = hexColor(agent.colorHex)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .then(
                                    // v0.1.12: baris agen aktif ikut Glass Lab.
                                    if (on) Modifier.nfdGlass(RoundedCornerShape(16.dp), p.glassStrong)
                                    else Modifier
                                )
                                .clickable { activePeer = index }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(color),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = agent.name.take(2).uppercase(),
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp, color = Color.White,
                                )
                            }
                            if (on) {
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = agent.name,
                                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp, color = p.ink,
                                    )
                                    Text(
                                        text = agent.role,
                                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                                    )
                                }
                            }
                        }
                    }
                }
                // Peralatan.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NfdButton(
                        text = "Diskusi antar agen",
                        solid = true,
                        onClick = {
                            val topic = input.ifBlank { "urutan rilis dan uji isolasi berikutnya" }
                            onRunDiscussion(topic)
                            notices.add("Diskusi dimulai — balasan agen muncul di halaman Grup.")
                            input = ""
                        },
                    )
                    NfdButton(
                        text = "Bersihkan log",
                        onClick = {
                            activeAgent?.let { onClearAgentLog(it) }
                            notices.clear()
                        },
                    )
                }
                // Sebutan @agen.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    agents.filter { it.on }.forEach { agent ->
                        NfdChip(
                            text = "@${agent.name}",
                            on = false,
                            onClick = {
                                activePeer = agents.indexOf(agent)
                                input = "@${agent.name} "
                            },
                        )
                    }
                }
                // Log obrolan — SATU scrollable vertikal layar ini
                // (perbaikan crash v0.1.1): LazyColumn berbatas
                // weight(1f), BUKAN Column verticalScroll bersarang
                // di dalam LazyColumn luar (itu yang meledak dengan
                // "infinity maximum height constraints").
                val logListState = rememberLazyListState()
                val logCount = if (activeAgent == null) 1 else
                    1 + notices.size + logMessages.size + if (!activeAgent.on) 1 else 0
                LaunchedEffect(logMessages.size, notices.size, activeAgent?.id, activeAgent?.on) {
                    if (logCount > 0) logListState.scrollToItem(logCount - 1)
                }
                LazyColumn(
                    state = logListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    if (activeAgent == null) {
                        item {
                            MessageBubble(from = null, text = "Belum ada agen. Tambah agen dulu di halaman Agen.", me = false, sys = true)
                        }
                    } else {
                        item {
                            MessageBubble(
                                from = null,
                                text = "Ruang obrolan agen. Pesanmu dijawab ${activeAgent.name} lewat sesi akun ${activeAgent.accountLabel}.",
                                me = false, sys = true,
                            )
                        }
                        itemsIndexed(notices, key = { i, n -> "$i-${n.hashCode()}" }) { _, notice ->
                            MessageBubble(from = null, text = notice, me = false, sys = true)
                        }
                        items(logMessages, key = { it.id }) { msg ->
                val me = msg.senderId == "user"
                            val sys = msg.senderId == "system"
                            Box(modifier = Modifier.fillMaxWidth()) {
                                MessageBubble(
                                    from = if (sys) null else accountForMemberLabel(accounts, msg.senderLabel, agents)?.label ?: msg.senderLabel,
                                    text = msg.text,
                                    me = me,
                                    sys = sys,
                                    fromColor = agents.firstOrNull {
                                        canonicalMemberKey(it.accountLabel) == canonicalMemberKey(msg.senderLabel) || canonicalMemberKey(it.name) == canonicalMemberKey(msg.senderLabel)
                                    }?.let { hexColor(it.colorHex) },
                                    modifier = Modifier.align(if (me) Alignment.CenterEnd else Alignment.CenterStart),
                                )
                            }
                        }
                        if (!activeAgent.on) {
                            item {
                                MessageBubble(
                                    from = null,
                                    text = "${activeAgent.name} sedang mati — nyalakan dulu di halaman Agen.",
                                    me = false, sys = true,
                                )
                            }
                        }
                    }
                }
                // Composer.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    NfdField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = "Tulis pesan untuk ${activeAgent?.name ?: "agen"}…",
                        modifier = Modifier.weight(1f),
                    )
                    NfdButton(
                        text = "Kirim",
                        solid = true,
                        onClick = {
                            val text = input.trim()
                            if (text.isBlank() || activeAgent == null) return@NfdButton
                            val mention = Regex("^@(\\S+)\\s*").find(text)
                            val target = mention?.let { m ->
                                agents.firstOrNull { it.name.equals(m.groupValues[1], ignoreCase = true) }
                            } ?: activeAgent
                            val clean = mention?.let { text.removePrefix(it.value) }?.ifBlank { text } ?: text
                            onSendAgentMessage(target, clean)
                            input = ""
                        },
                    )
                }
            }
        }
    }
}

// ======================================================================
// HALAMAN AKTIVITAS — grafik 7 hari + umpan kejadian.
// ======================================================================

@Composable
fun AktivitasPage(
    accounts: List<MuseAccount>,
    agents: List<NfdAgent>,
    groupMessages: List<LocalGroupMessage>,
    dailyActivity: List<DailyActivityPoint>,
    feedItems: List<FeedItem>,
    telemetry: HomeTelemetry? = null,
    onOpenGlassLab: () -> Unit = {},
    searchQuery: String = "",
    onSyncQuotas: () -> Unit = {},
    onOpenObrolan: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onDriveBackup: () -> Unit = {},
    onDriveRestore: () -> Unit = {},
    onSetWebViewPower: (Boolean) -> Unit = {},
) {
    val p = NfdColors
    val webViewCtx = androidx.compose.ui.platform.LocalContext.current
    var webViewOn by remember {
        mutableStateOf(com.you.ai.WebViewPowerStore.isEnabled(webViewCtx))
    }
    // v0.4.57 (Bos): Tools kecilin — Sesi + log lipat,
    // tutup default.
    var sesiOpen by remember { mutableStateOf(false) }
    var logOpen by remember { mutableStateOf(false) }
    // v0.1.8: pencarian top bar — filter umpan kejadian by teks/pengirim.
    val shownFeed = feedItems.filter {
        searchQuery.isBlank() ||
            it.text.contains(searchQuery, ignoreCase = true) ||
            it.who.contains(searchQuery, ignoreCase = true)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // v0.1.7: judul halaman + gerigi Lab Kaca di depannya
        // (perintah Bos) — seperti judul di halaman lain.
        // Kartu statistik TETAP ADA di halaman Aktivitas (koreksi Bos):
        // 4 kartu di atas, lalu grafik 7 hari, lalu umpan kejadian.
        // v0.1.6: judul "Aktivitas tujuh hari" + subtitle-nya DIHAPUS
        // (perintah Bos, screenshot 19476_90_fd58.jpg) — grafik 7
        // hari di bawahnya TETAP ada.
        // v0.4.61 (Bos: "Seharusnya alat bantu tols di atas"):
        // Alat bantu paling atas, di atas kartu statistik.
        // Alat bantu (spek drawer): grid 2, kartu radius 22.
        // Youai (Bos): Sinkron kuota, Obrolan agen, Glass Lab
        // dihapus dari Tools — tinggal Backup + Restore.
        // Provider AI paling atas Tools (Bos), kartu lipat.
        ProviderAiSection()
        EmployeeProfileSection()
        ToolsServerAutoSection()
        ToolsUpdateProxySection(accounts)
        // Backup & Restore lengkap pindah ke Tools (Bos), dobel Pengaturan dihapus.
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("Backup & Restore", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 15.2.sp, color = p.ink)
                Text("Akun + sesi login, Drive atau file.", fontFamily = NeueEinstellung, fontSize = 12.48.sp, color = p.inkSoft)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WideButton(text = "Backup Drive", primary = false, withBg = true, modifier = Modifier.weight(1f), onClick = onDriveBackup)
                    WideButton(text = "Restore Drive", primary = false, withBg = true, modifier = Modifier.weight(1f), onClick = onDriveRestore)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WideButton(text = "Backup File", primary = false, withBg = true, modifier = Modifier.weight(1f), onClick = onExportBackup)
                    WideButton(text = "Restore File", primary = false, withBg = true, modifier = Modifier.weight(1f), onClick = onImportBackup)
                }
            }
        }
        // v0.4.67 (Bos: "Tambahin di tols"): saklar on/off WebView.
        // Off = semua WebView akun dibekuin, on = dibangunin lagi.
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_gauge),
                    contentDescription = "WebView",
                    tint = p.gold2,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WebView",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.88.sp, color = p.ink, maxLines = 1,
                    )
                    Text(
                        text = if (webViewOn) "Semua WebView akun jalan" else "Semua WebView dibekuin",
                        fontFamily = NeueEinstellung,
                        fontSize = 12.sp, color = p.inkSoft, maxLines = 1,
                    )
                }
                PillSwitch(
                    checked = webViewOn,
                    onCheckedChange = {
                        webViewOn = it
                        onSetWebViewPower(it)
                    },
                )
            }
        }
        // v0.4.62 urutan final Bos: Tools, Rincian (Sesi),
        // Statistik aktivitas, Grafik.
        // Kartu Sesi (telemetri lokal — WebView hangat, cookie, RAM).
        telemetry?.let { t ->
            GlassCard(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable { sesiOpen = !sesiOpen },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Sesi",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp, color = p.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "RAM ${t.appHeapUsedMb}/${t.appHeapMaxMb} MB",
                            fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (sesiOpen) "Tutup" else "Buka",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.gold2,
                        )
                    }
                    if (sesiOpen) {
                        Spacer(modifier = Modifier.height(6.dp))
                        SessionRow(label = "WebView hangat", value = "${t.warmWebViewCount}")
                        SessionRow(label = "Profil ber-cookie", value = "${t.cookieProfileCount}")
                        SessionRow(label = "Versi WebView", value = t.webViewVersion)
                        SessionRow(label = "RAM app", value = "${t.appHeapUsedMb} / ${t.appHeapMaxMb} MB")
                        SessionRow(label = "RAM perangkat", value = "${t.deviceRamPercent}% terpakai")
                        SessionRow(
                            label = "muse.ai",
                            value = when (t.museOnline) { true -> "online"; false -> "offline"; null -> "—" },
                        )
                    }
                }
            }
        }
        StatsRow(accounts = accounts, agents = agents, groupMessages = groupMessages)
        // Grafik (file: .chart-card).
        // v0.4.61 (Bos: "Kebalik acak acakan"): dulu Row tinggi
        // tetap 130dp, kolom tertinggi (angka+batang 92+label)
        // lewat dari itu jadi kepotong/geser dan label tidak
        // pas di bawah batangnya. Sekarang tiap kolom sama
        // tinggi: angka tetap, area batang tetap 92dp batang
        // nempel bawah, label hari tepat di bawah batang.
        // Urutan data kronologis 7 hari terakhir, hari ini
        // paling kanan.
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val points = dailyActivity.takeLast(7)
                val max = points.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
                points.forEach { point ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "${point.count}",
                            fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier.height(46.dp).fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .height((point.count.toFloat() / max * 46).dp.coerceAtLeast(4.dp))
                                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 5.dp, bottomEnd = 5.dp))
                                    .nfdGlass(
                                        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 5.dp, bottomEnd = 5.dp),
                                        Color.White.copy(alpha = 0.55f),
                                        minTintAlpha = 0.35f,
                                    ),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = point.dayLabel,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.inkSoft,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        // Umpan (file: .feed-card).
        GlassCard(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { logOpen = !logOpen }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Log",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp, color = p.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${shownFeed.size}",
                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (logOpen) "Tutup" else "Buka",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp, color = p.gold2,
                    )
                }
                if (logOpen) {
                if (shownFeed.isEmpty()) {
                    Text(
                        text = "Belum ada kejadian.",
                        fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.inkSoft,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
                shownFeed.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            text = item.time,
                            fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.gold,
                            modifier = Modifier.width(44.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                            Row {
                                Text(
                                    text = item.who,
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp, color = p.ink,
                                )
                                Text(
                                    text = " ${item.text}",
                                    fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.ink,
                                    lineHeight = 20.sp,
                                )
                            }
                        }
                    }
                    if (index < feedItems.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(p.edgeSoft),
                        )
                    }
                }
                }
            }
        }
        // Ruang di bawah dock kaca melayang (v0.1.3: 150dp — dock ~76dp + gesture bar + jarak aman, supaya item terakhir bisa di-scroll sampai terlihat utuh DI ATAS dock; dock sendiri tidak diubah).
        Spacer(modifier = Modifier.height(28.dp))
    }
}

// ======================================================================
// LAYAR CHAT GRUP (penuh) — dibuka dari kartu grup.
// ======================================================================

// v0.1.8: pilihan menu lampiran di composer chat grup (tombol "+").
enum class GroupAttachAction { CAMERA, PHOTO, VIDEO, AUDIO, FILE, POLL }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NfdGroupChat(
    group: LocalGroup,
    messages: List<LocalGroupMessage>,
    accounts: List<MuseAccount>,
    agents: List<NfdAgent>,
    relayRunning: Boolean,
    relayStatusText: String,
    onBack: () -> Unit,
    onSend: (String, LocalGroupMessage?) -> Unit,
    onToggleQa: (Boolean) -> Unit,
    onChangeGroupPhoto: (LocalGroup) -> Unit = {},
    onChangeSenderPhoto: (String) -> Unit = {},
    onEditMessage: (LocalGroupMessage, String) -> Unit = { _, _ -> },
    onDeleteMessage: (LocalGroupMessage) -> Unit = {},
    onStopRelay: () -> Unit,
    /** v0.1.8: kirim marker fitur tim (pin/polling) — MainActivity
     *  merutekan ke Bridge bila diatur + realtime bila mode SKY,
     *  supaya anggota lain menerima pin/polling Bos. */
    onSendMarkerText: (String) -> Unit = {},
    /** v0.1.8: lampiran yang sudah dipilih (tombol "+") tapi belum
     *  dikirim — ditampilkan sebagai chip di atas composer. */
    pendingAttachments: List<GroupAttachment> = emptyList(),
    onRemoveAttachment: (GroupAttachment) -> Unit = {},
    onAttachAction: (GroupAttachAction) -> Unit = {},
    onCreatePoll: (String, List<String>) -> Unit = { _, _ -> },
    /** v0.4.21: hapus poling (tekan lama kartu) — MainActivity
     *  menghapus dari TeamStore + mengirim marker deleted. */
    onDeletePoll: (String) -> Unit = {},
    /** v0.1.6: kontrol grup pindah dari kartu daftar ke layar chat
     *  (tab Grup kini ringkas ala Muse Multi; kontrol tinggal di
     *  chat seperti GroupChatView Muse Multi). */
    onSetTransportMode: (String) -> Unit = {},
    onSetRelayRounds: (Int) -> Unit = {},
    onStartAutoMode: () -> Unit = {},
    onStopAutoMode: () -> Unit = {},
    onRunQa: (String) -> Unit = {},
    autoRunning: Boolean = false,
    /** v0.1.1 "buka pesan di peringkatnya": id pesan tujuan lompat
     *  (dari notifikasi mention / ketukan kutipan / pratinjau grup).
     *  Null = perilaku lama, buka di pesan terakhir. */
    scrollToMessageId: String? = null,
    onScrollToMessageConsumed: () -> Unit = {},
    /** Elixir v0.2.0: kartu profil anggota — tombol Buka akun. */
    onOpenAccount: (MuseAccount) -> Unit = {},
    // v0.4.37: kartu profil ngikutin kartu akun, ubah di grup
    // berubah di akun (foto/nama/gelar satu data).
    onChangeAccountPhoto: (MuseAccount) -> Unit = {},
    onRenameMember: (MuseAccount, String) -> Unit = { _, _ -> },
    onSetMemberTitle: (MuseAccount, String) -> Unit = { _, _ -> },
    // v0.3.67 (Bos): chip anggota atas grup dihapus, sudah ada
    // di Mission Control.
    showMemberChips: Boolean = false,
) {
    val p = NfdColors
    val buzzCtx = androidx.compose.ui.platform.LocalContext.current
    val lab = LocalGlassLab.current
    // v0.1.8: chat grup ikut punya SUMBER Haze — sebelumnya tidak
    // ada Modifier.haze di layar ini sama sekali, jadi semua
    // permukaan kaca di chat grup tidak pernah bisa blur.
    val hazeState = LocalHazeState.current
    val context = LocalContext.current
    // v0.3.92 (Bos): setting header (batas header + pil
    // Tugas BG/transparan) HANYA berlaku mode header/
    // drawer di bawah. Mode samping jangan diubah,
    // tetap persis v0.3.91.
    // v0.3.94 (Bos): mode bawah dibaca LANGSUNG dari pref
    // drawer_mode tiap recompose, tanpa cache remember —
    // bukti mode yg aktif di kode, tidak stale sesudah
    // ganti setting Drawer Samping/Bawah.
    val drawerBawah = context.getSharedPreferences(
        "elixir_drawer", android.content.Context.MODE_PRIVATE,
    ).getString("drawer_mode", "samping") == "bawah"
    // Tinggi header atas terukur, buat spacer isi chat di
    // mode bawah (bar Tugas melayang transparan di bawahnya).
    var headerTopPx by remember { mutableStateOf(180) }
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val lastReadAtOpen = remember(group.id) { context.getSharedPreferences("elixir_group_read", android.content.Context.MODE_PRIVATE).getLong("last_read_" + group.id, 0L) }
    // v0.4.54 (Bos: lag ANR): posisi scroll disimpan sekali
    // sesudah scroll berhenti, bukan edit SharedPreferences
    // tiap indeks item berubah selama scroll cepat.
    LaunchedEffect(listState.isScrollInProgress, group.id) {
        if (!listState.isScrollInProgress) {
            context.getSharedPreferences("elixir_scroll", android.content.Context.MODE_PRIVATE)
                .edit().putInt(group.id, listState.firstVisibleItemIndex).apply()
        }
    }
    var input by remember(group.id) { mutableStateOf(context.getSharedPreferences("elixir_drafts", android.content.Context.MODE_PRIVATE).getString(group.id, "") ?: "") }
    LaunchedEffect(input, group.id) { context.getSharedPreferences("elixir_drafts", android.content.Context.MODE_PRIVATE).edit().putString(group.id, input).apply() }
    // v0.1.6: topik Tanya Jawab (dulu di kartu daftar grup).
    var qaTopic by remember { mutableStateOf("") }
    // v0.1.8: panel kontrol grup DISEMBUNYIKAN dari layar chat —
    // dibuka lewat ikon gerigi di header (sejajar avatar grup),
    // ketuk lagi untuk tutup. Pesan dapat ruang layar utama.
    var controlsOpen by remember { mutableStateOf(false) }
    var detailOpen by remember { mutableStateOf(false) }
    // v0.3.6 (Bos): grup dibuka = pesan sampai terbaru dianggap
    // dibaca, badge daftar grup ikut turun.
    LaunchedEffect(group.id, messages.maxOfOrNull { it.epochMs } ?: 0L) {
        com.you.ai.GroupReadStore.markRead(
            context, group.id, messages.maxOfOrNull { it.epochMs } ?: 0L,
        )
    }
    // v0.3.6 (Bos): panel tugas ala Muse Multi dari titik header.
    var showTaskDialog by remember { mutableStateOf(false) }
    // v0.4.12 (Bos): panel MVP di header, bukan kanan panel Kerja.
    var showMvpPanel by remember { mutableStateOf(false) }
    // v0.4.23 (Bos): panel checklist tes otomatis per proyek.
    var showChecklistPanel by remember { mutableStateOf(false) }
    // v0.3.60 (Bos/V200): ketuk pil roadmap = lihat lengkap.
    var expandedTaskKey by remember { mutableStateOf<String?>(null) }
    // Kunci menu tugas unik per tugas (msgId+no+judul): beberapa tugas
    // bisa berasal dari pesan roadmap yang sama, menu jangan numpuk.
    var taskMenuKey by remember { mutableStateOf<String?>(null) }
    var hiddenTaskIds by remember {
        mutableStateOf(
            context.getSharedPreferences("elixir_hidden_tasks", android.content.Context.MODE_PRIVATE)
                .getStringSet("ids", emptySet())?.toSet() ?: emptySet()
        )
    }
    // v0.3.26 (Bos): tugas progres yang sudah lama (lebih
    // 30 menit sejak pesan tugasnya) dianggap selesai
    // otomatis — indikator tidak kuning/berkedip selamanya
    // karena tugas lama tidak pernah ditandai selesai.
    var taskNowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            taskNowMs = System.currentTimeMillis()
        }
    }
    fun taskStale(epochMs: Long): Boolean =
        epochMs <= 0L || taskNowMs - epochMs > 30L * 60L * 1000L
    // v0.3.22 (Bos): anggota yang tugas terakhirnya masih
    // berjalan (progres:, belum jadi/stuck/gagal — pemetaan
    // sama persis panel tugas, tugas disembunyikan tidak
    // dihitung) -> border bubble chatnya berdenyut kuning.
    // v0.4.54: parse seluruh riwayat di Default, main thread
    // cuma menerapkan hasil (nilai lama tetap tampil selama
    // parse berikutnya jalan).
    val runningTaskLabels by produceState<Set<String>>(
        emptySet(), messages, hiddenTaskIds, taskNowMs,
    ) {
        value = withContext(Dispatchers.Default) {
        messages
            .filter { message ->
                message.senderId.startsWith("bridge:") &&
                    message.id !in hiddenTaskIds &&
                    (message.text.contains("progres:", ignoreCase = true) ||
                        message.text.contains("jadi:", ignoreCase = true) ||
                        message.text.contains("stuck:", ignoreCase = true) ||
                        message.text.contains("gagal:", ignoreCase = true))
            }
            .groupBy { it.senderLabel }
            .values.map { it.last() }
            .filter { message ->
                val lower = message.text.lowercase()
                lower.contains("progres:") &&
                    !lower.contains("jadi:") &&
                    !lower.contains("stuck:") &&
                    !lower.contains("gagal:") &&
                    !taskStale(message.epochMs)
            }
            .map { it.senderLabel }
            .toSet()
        }
    }
    // v0.1.51 (Bos: indikator sedang bekerja kayak Muse, ke semua
    // anggota, di header bawah nama chat, hilang saat selesai):
    // anggota bekerja = tugas progres berjalan (semua anggota
    // Bridge/realtime) + anggota giliran relay/DM saat ini
    // (dari relayStatusText realtime broadcast service).
    val relayWorkingLabel = remember(relayRunning, relayStatusText) {
        if (!relayRunning) null else Regex(
            "(?:Menunggu balasan|Mengirim pesan ke|Mengirim ulang ke|Membuka sesi|Melampirkan file ke) (.+?)(?:…| •|$)|Giliran (.+?) •"
        ).find(relayStatusText)?.let { m ->
            (m.groupValues[1].ifBlank { m.groupValues[2] })
                .trim().trimEnd('…').trim()
                .replace(Regex("\\s+\\d+dtk$"), "")
                .takeIf { it.isNotBlank() }
        }
    }
    val workingLabels = remember(runningTaskLabels, relayWorkingLabel) {
        (runningTaskLabels + listOfNotNull(relayWorkingLabel)).distinct()
    }
    val anyoneWorking = workingLabels.isNotEmpty() || relayRunning
    var workingDotTick by remember { mutableStateOf(0) }
    LaunchedEffect(anyoneWorking) {
        while (anyoneWorking) {
            delay(400)
            workingDotTick = (workingDotTick + 1) % 4
        }
    }
    // Elixir v0.2.0: ketuk avatar/nama anggota = kartu profil.
    var profileLabel by remember { mutableStateOf<String?>(null) }
    // v0.1.8: pencarian di chat grup (ala video M-muse Velix) —
    // ketuk ikon cari di header, kolom "Cari di grup ini" muncul
    // di bawah header dan memfilter pesan (teks/pengirim).
    var chatSearchOpen by remember { mutableStateOf(false) }
    var chatQuery by remember { mutableStateOf("") }
    // v0.4.22: baris marker vote teks tidak tampil mentah di chat;
    // teks penjelasan sesudahnya tetap tampil.
    // v0.4.24: di-remember, regex marker tidak jalan tiap recompose.
    val cleanMessages by produceState<List<LocalGroupMessage>>(
        emptyList(), messages,
    ) {
        value = withContext(Dispatchers.Default) {
            messages.mapNotNull { msg ->
        // v0.3.58 (Bos): format [roadmap]/[progres] tidak tampil
        // di chat; panel roadmap + lampu PP tetap membacanya dari
        // `messages` mentah di bawah.
        var stripped = stripRoadmapFormatLines(msg.text)
        if (TeamStore.hasTextVoteMarker(stripped)) {
            stripped = TeamStore.stripTextVoteMarker(stripped)
        }
        if (stripped == msg.text) msg
        else if (stripped.isBlank() && msg.attachmentUri == null && msg.attachments.isEmpty()) null
        else msg.copy(text = stripped)
            }
        }
    }
    val shownMessages by produceState<List<LocalGroupMessage>>(
        emptyList(), cleanMessages, chatQuery,
    ) {
        value = if (chatQuery.isBlank()) cleanMessages
        else withContext(Dispatchers.Default) {
            cleanMessages.filter {
                it.text.contains(chatQuery, ignoreCase = true) ||
                    it.senderLabel.contains(chatQuery, ignoreCase = true)
            }
        }
    }
    // v0.4.54 (Bos: lag ANR skipped frames ribuan): render
    // chat dibatasi jendela pesan terakhir; riwayat penuh
    // tetap ada di shownMessages, tombol di atas daftar
    // memuat 150 pesan lama berikutnya tanpa menghapus
    // apa pun. Cari + lompat kutipan memperluas jendela
    // sampai targetnya masuk.
    var renderWindow by remember(group.id, chatQuery) {
        mutableIntStateOf(150)
    }
    val windowedMessages = remember(shownMessages, renderWindow) {
        if (shownMessages.size <= renderWindow) shownMessages
        else shownMessages.takeLast(renderWindow)
    }
    val hiddenOlderCount = shownMessages.size - windowedMessages.size
    // Menu long-press gelembung: Salin (+ Edit untuk pesan sendiri).
    var msgMenu by remember { mutableStateOf<LocalGroupMessage?>(null) }
    // v0.3.5 (Bos): mode Pilih teks ala Telegram — id pesan yang
    // teksnya sedang bisa diseleksi sebagian.
    var textSelectMsgId by remember { mutableStateOf<String?>(null) }
    // v0.2.4: reaksi emoji ala Telegram — persisten per grup+pesan.
    val reactionPrefs = remember { context.getSharedPreferences("elixir_reactions", android.content.Context.MODE_PRIVATE) }
    val reactions = remember(group.id) {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            reactionPrefs.all.forEach { (k, v) ->
                if (k.startsWith(group.id + ":") && v is String) put(k.removePrefix(group.id + ":"), v)
            }
        }
    }
    fun setReaction(msgId: String, emoji: String) {
        if (reactions[msgId] == emoji) {
            reactions.remove(msgId)
            reactionPrefs.edit().remove(group.id + ":" + msgId).apply()
        } else {
            reactions[msgId] = emoji
            reactionPrefs.edit().putString(group.id + ":" + msgId, emoji).apply()
        }
    }
    var editMsg by remember { mutableStateOf<LocalGroupMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    // v0.1.1: menu long-press ala Muse Multi (MessageActionMenu) —
    // Balas (kutip saja), Salin, Pin, Pilih (multi-pilih),
    // Edit (pesan sendiri).
    var replyTarget by remember { mutableStateOf<LocalGroupMessage?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedIds.isNotEmpty()
    // Pin ala Muse Multi (TeamStore): dibaca ulang tiap pinTick,
    // tiap pesan baru, DAN tiap 5 detik selama chat terbuka — pin
    // dari anggota lain yang masuk lewat impor Bridge/realtime
    // (marker difilter dari pesan terlihat) kini tampil live tanpa
    // harus buka ulang chat.
    var pinTick by remember { mutableStateOf(0) }
    var refreshTick by remember { mutableStateOf(0) }
    LaunchedEffect(group.id) {
        while (true) {
            delay(5000)
            refreshTick++
        }
    }
    val pinnedMsg by produceState<com.you.ai.PinnedMessage?>(
        null, pinTick, refreshTick, messages.size,
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching { TeamStore.pinned(context, group.id, group.name) }.getOrNull()
        }
    }
    // v0.1.8: polling aktif di grup ini (TeamStore) — dibaca ulang
    // tiap refreshTick supaya polling/vote dari anggota lain ikut
    // tampil live.
    // v0.4.22: vote marker teks yang sudah terlanjur masuk riwayat
    // sebelum update ini ikut diimpor (idempoten, upsert per pemilih).
    // v0.4.24: impor vote history di IO + hanya pesan marker,
    // defensif try/catch sempit, tidak blokir main thread/startup.
    LaunchedEffect(messages) {
        val markerMsgs = messages.filter { it.text.contains("[tim:polling-vote]") || it.text.contains("[vote ") }
        if (markerMsgs.isNotEmpty()) withContext(Dispatchers.IO) {
            markerMsgs.forEach { msg ->
                runCatching { TeamStore.importTextVote(context, msg.text, msg.senderLabel) }
            }
        }
    }
    val polls by produceState<List<com.you.ai.TeamPoll>>(
        emptyList(), pinTick, refreshTick, group.id, messages,
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching { TeamStore.polls(context, group.id, group.name) }
                .getOrNull() ?: emptyList()
        }
    }
    // v0.1.8: menu lampiran "+" + dialog buat polling.
    var attachMenuOpen by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    var pollDialogOpen by remember { mutableStateOf(false) }
    var pollQuestion by remember { mutableStateOf("") }
    val pollOptions = remember { mutableStateListOf("", "") }
    // v0.4.21: poling yang mau dihapus (tekan lama kartu poling).
    var pollToDelete by remember { mutableStateOf<com.you.ai.TeamPoll?>(null) }
    // v0.4.22: dialog "Lihat hasil" poling gaya Telegram.
    var pollResultsFor by remember { mutableStateOf<com.you.ai.TeamPoll?>(null) }
    // v0.1.8: label anggota grup — akun grup + pengirim yang pernah
    // berkirim di grup ini (mencakup anggota Bridge tanpa akun
    // lokal). Dipakai ulang pemilih mention DAN baris chip anggota.
    val memberLabels = remember(group.memberIds, accounts) {
        // v0.4.20: chip mengikuti daftar anggota hasil Edit
        // anggota PERSIS, dedup kanonis satu orang.
        // v0.4.42 (Bos: chip "vinoxda_9" tapi kartu profil
        // "vinoxda9", "Belum bener yah ini"): nama tampil chip =
        // nama akun PERSIS sama dengan kartu profil/kartu akun.
        // Nama mentah pengirim grup (vinoxda_9, experimid,
        // ferrdo, Rocky) tidak lagi menang atas label akun —
        // satu orang satu nama tampil di semua tempat. Label
        // ini juga dipakai pemilih Mention + daftar anggota.
        dedupMemberLabels(
            accounts.filter { it.id in group.memberIds }.map { it.label }
        )
    }
    // Waktu aktif terakhir per anggota (kunci kanonis, jadi varian
    // nama pengirim tetap nyambung ke chip label akun).
    val lastActiveByLabel by produceState<Map<String, Long>>(
        emptyMap(), messages,
    ) {
        value = withContext(Dispatchers.Default) {
            messages.groupBy { canonicalMemberKey(it.senderLabel) }
                .mapValues { (_, msgs) -> msgs.maxOf { it.epochMs } }
        }
    }
    // v0.3.5 (Bos mau mengubah gelar anggota): gelar per label
    // anggota disimpan lokal, menimpa peran agen di chip.
    val titlePrefs = remember { context.getSharedPreferences("elixir_titles", android.content.Context.MODE_PRIVATE) }
    var titles by remember {
        mutableStateOf(
            titlePrefs.all.entries
                .filter { it.value is String }
                .associate { it.key to (it.value as String) }
        )
    }
    // v0.4.37: gelar dibaca ulang berkala — diubah dari akun
    // langsung berubah di chip grup tanpa buka ulang chat.
    LaunchedEffect(refreshTick) {
        val fresh = titlePrefs.all.entries
            .filter { it.value is String }
            .associate { it.key to (it.value as String) }
        if (fresh != titles) titles = fresh
    }
    // Peran agen per label akun (misal "senior"/Koordinator),
    // ditimpa titel akun, ditimpa gelar yang Bos tetapkan.
    val roleByLabel = remember(agents, accounts, titles) {
        agents.associate { canonicalMemberKey(it.accountLabel) to it.role } +
            accounts.filter { it.title.isNotBlank() }
                .associate { canonicalMemberKey(it.label) to it.title } +
            titles.mapKeys { canonicalMemberKey(it.key) }
    }
    // Label Bos sendiri: pesannya tersimpan sebagai "Kamu" — tampil
    // sebagai label akun agen NFD (bila ada), kalau tidak "Bos".
    val bosLabel = remember(agents) {
        agents.firstOrNull { it.name == "Elixir" }?.accountLabel ?: "Bos"
    }
    // v0.4.42: nama mentah pengirim/kutipan (vinoxda_9,
    // experimid, ferrdo, Rocky) ditampilkan sebagai nama akun
    // orang yang sama (kanonis+alias), persis kartu profil.
    val memberAliases = remember(accounts) {
        context.getSharedPreferences("elixir_member_aliases", android.content.Context.MODE_PRIVATE)
            .all.entries.filter { it.value is String }
            .associate { it.key to (it.value as String) }
    }
    fun displayMemberLabel(raw: String): String =
        if (raw == "Kamu") bosLabel
        else mapOf(
            "experimid" to "soekarno", "denzxda" to "soeharto",
            "vinoxda9" to "bjhabibie", "eosxda" to "gusdur",
            "skyzthz" to "megawati", "blackxda" to "sby",
            "ferdo" to "jokowidodo", "nfd" to "prabowo",
        )[canonicalMemberKey(raw)]
            ?: accountForMemberLabel(accounts, raw, agents, memberAliases)?.label ?: raw
    // v0.4.20: jumlah header = jumlah daftar anggota hasil Edit
    // anggota (dedup kanonis), sama persis dengan chip yang
    // tampil. Chat pribadi tetap 1.
    val memberCount = if (group.privateAccountId != null) 1
        else memberLabels.size.coerceAtLeast(1)
    // v0.3.56 (Bos): roadmap tugas otomatis dari laporan room.
    fun normTaskStatus(raw: String): String {
        val t = raw.lowercase()
        return when {
            // v0.4.23 (Bos): "belum selesai/lolos" jangan
            // kebaca selesai; lolos/terverifikasi = selesai.
            "belum" in t -> "belum"
            "tidak lolos" in t || "gagal" in t -> "gagal"
            "stuk" in t || "stuck" in t -> "stuk"
            "selesai" in t || "jadi" in t || "beres" in t ||
                "lolos" in t || "terverifikasi" in t -> "selesai"
            // v0.3.62 (Bos): status tes kuning dihilangkan,
            // tes dihitung berjalan.
            else -> "berjalan"
        }
    }
    val roadmapTasks by produceState<List<RoadmapTask>>(
        emptyList(), messages, hiddenTaskIds, taskNowMs, accounts, agents,
    ) {
        value = withContext(Dispatchers.Default) {
        val defs = linkedMapOf<Int, RoadmapTask>()
        val reports = mutableListOf<RoadmapTask>()
        messages.filter { it.id !in hiddenTaskIds }.forEach { message ->
            val sender = displayMemberLabel(message.senderLabel)
            // v0.4.52 (Bos): daftar T Megawati + [klaim] masuk
            // panel Tugas otomatis, urut waktu pesan.
            parseOpenTaskLines(message.text).forEach { t ->
                defs[t.no] = RoadmapTask(
                    no = t.no,
                    title = t.title,
                    owner = if (t.owner.isBlank()) "" else displayMemberLabel(t.owner),
                    schedule = "T" + t.no,
                    status = t.status,
                    epochMs = message.epochMs,
                    msgId = message.id,
                )
            }
            parseClaimLine(message.text)?.let { claim ->
                val old = defs[claim.no]
                defs[claim.no] = RoadmapTask(
                    no = claim.no,
                    title = old?.title?.takeIf { it.isNotBlank() }
                        ?: claim.detail.ifBlank { "Tugas T" + claim.no },
                    owner = displayMemberLabel(claim.owner),
                    schedule = "T" + claim.no,
                    status = "berjalan",
                    epochMs = message.epochMs,
                    msgId = message.id,
                )
            }
            parseRekapTasks(message.text).forEach { t ->
                val old = defs[t.no]
                defs[t.no] = RoadmapTask(
                    no = t.no,
                    title = old?.title?.takeIf { it.isNotBlank() }
                        ?: t.title.ifBlank { "Tugas T" + t.no },
                    owner = if (t.owner.isBlank()) "" else displayMemberLabel(t.owner),
                    schedule = "T" + t.no,
                    status = t.status,
                    epochMs = message.epochMs,
                    msgId = message.id,
                )
            }
            message.text.lines().forEach { rawLine ->
                val line = rawLine.trim()
                val lower = line.lowercase()
                when {
                    lower.startsWith("[roadmap]") || lower.startsWith("[jadwal]") -> {
                        val body = line.substringAfter(']').trim()
                        val parts = body.split('|').map { it.trim() }
                        val no = parts.firstOrNull()?.filter { it.isDigit() }?.toIntOrNull()
                        if (no != null && parts.size >= 2) {
                            defs[no] = RoadmapTask(
                                no = no,
                                title = parts[1].ifBlank { "Tugas $no" },
                                owner = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                                    ?.let { displayMemberLabel(it) } ?: sender,
                                schedule = parts.getOrNull(3) ?: "",
                                status = parts.getOrNull(4)?.let { normTaskStatus(it) } ?: "belum",
                                epochMs = message.epochMs,
                                msgId = message.id,
                            )
                        }
                    }
                    lower.startsWith("[progres]") ||
                        lower.startsWith("[kerja]") -> {
                        // v0.4.3 (Bos via NFD): [kerja] dibaca panel
                        // Tugas/Kerja sama seperti [progres], tapi
                        // tidak tampil di chat (strip di atas).
                        val isKerja = lower.startsWith("[kerja]")
                        val parts = line.substringAfter(']').split('|').map { it.trim() }
                        // [progres] nama | 1 | status  ATAU  [progres] 1 | status
                        // [kerja] judul  ATAU  [kerja] judul | status juga boleh.
                        val noIdx = parts.indexOfFirst { part ->
                            part.filter { it.isDigit() }.isNotEmpty() &&
                                part.all { it.isDigit() || it == '.' || it == ')' || it == ' ' }
                        }
                        val statusPart = parts.lastOrNull() ?: ""
                        val owner = if (noIdx > 0) displayMemberLabel(parts[0]) else sender
                        val no = if (noIdx >= 0)
                            parts[noIdx].filter { it.isDigit() }.toIntOrNull() else null
                        // v0.3.62 (Bos): rincian tugas hilang,
                        // cuma nomor+nama+berjalan — judul lama
                        // ngambil parts[1] yang isinya nomor itu
                        // sendiri. Judul = bagian sesudah nomor
                        // sebelum status: [progres] nama | 1 |
                        // judul tugas | berjalan, atau tanpa
                        // nomor [progres] nama | judul | berjalan.
                        // Nomor tetap tidak tampil di pil.
                        val title = when {
                            no != null && defs[no] != null -> defs[no]!!.title
                            noIdx >= 0 && parts.size > noIdx + 2 ->
                                parts.subList(noIdx + 1, parts.size - 1)
                                    .joinToString(" · ")
                            noIdx < 0 && parts.size >= 3 ->
                                parts.subList(1, parts.size - 1)
                                    .joinToString(" · ")
                            // [kerja] judul saja / judul | status:
                            // judulnya bagian pertama, pemilik pengirim.
                            isKerja && noIdx < 0 && parts.size in 1..2 ->
                                parts.firstOrNull() ?: ""
                            else -> ""
                        }
                        reports += RoadmapTask(
                            no = no ?: 0,
                            title = title,
                            owner = owner,
                            schedule = "",
                            // [kerja] judul tanpa status = berjalan.
                            status = if (isKerja && parts.size == 1) "berjalan"
                                else normTaskStatus(statusPart),
                            epochMs = message.epochMs,
                            msgId = message.id,
                        )
                    }
                }
            }
            // Format lama: progres:/jadi:/stuck:/gagal:
            val lowerAll = message.text.lowercase()
            if (message.senderId.startsWith("bridge:") &&
                listOf("progres:", "jadi:", "stuck:", "gagal:").any { it in lowerAll }
            ) {
                val status = when {
                    "gagal:" in lowerAll -> "gagal"
                    "stuck:" in lowerAll -> "stuk"
                    "jadi:" in lowerAll -> "selesai"
                    taskStale(message.epochMs) -> "selesai"
                    else -> "berjalan"
                }
                val title = message.text.lineSequence()
                    .firstOrNull { l ->
                        listOf("progres:", "jadi:", "stuck:", "gagal:")
                            .any { it in l.lowercase() }
                    }
                    ?.substringAfter(':')?.trim()?.take(80)
                    ?.ifBlank { "Tugas $sender" } ?: "Tugas $sender"
                reports += RoadmapTask(0, title, sender, "", status, message.epochMs, message.id)
            }
        }
        // Terapkan laporan ke definisi roadmap (nomor cocok),
        // laporan tanpa nomor jadi tugas sendiri urut waktu.
        val merged = defs.toMutableMap()
        var nextNo = (merged.keys.maxOrNull() ?: 0) + 1
        reports.sortedBy { it.epochMs }.forEach { report ->
            val key = when {
                report.no > 0 && merged.containsKey(report.no) -> report.no
                report.no > 0 -> report.no
                else -> merged.entries.firstOrNull { (_, task) ->
                    canonicalMemberKey(task.owner) == canonicalMemberKey(report.owner) &&
                        task.status != "selesai"
                }?.key
            }
            if (key != null) {
                val old = merged[key]
                merged[key] = RoadmapTask(
                    no = key,
                    title = old?.title?.takeIf { it.isNotBlank() }
                        ?: report.title.ifBlank { "Tugas $key" },
                    owner = report.owner.ifBlank { old?.owner ?: "" },
                    schedule = old?.schedule ?: "",
                    status = report.status,
                    epochMs = report.epochMs,
                    msgId = report.msgId,
                )
            } else {
                // Satu tugas berjalan per anggota dari format lama:
                // laporan terbaru anggota itu menimpa yang lama.
                val existing = merged.entries.firstOrNull { (_, task) ->
                    canonicalMemberKey(task.owner) == canonicalMemberKey(report.owner) &&
                        task.schedule.isBlank()
                }?.key
                val no = existing ?: nextNo++
                merged[no] = report.copy(no = no)
            }
        }
        merged.values.sortedBy { it.no }
        }
    }
    // Lampu PP: status paling aktif milik anggota itu.
    val memberTaskStatus = remember(roadmapTasks) {
        // v0.3.60 (Bos): anggota tidak ada tugas (atau cuma
        // tugas selesai) = indikator lampu di header hilang.
        // v0.3.62 (Bos): indikator abu "belum" dihapus.
        val priority = listOf("berjalan", "stuk", "gagal")
        roadmapTasks.groupBy { canonicalMemberKey(it.owner) }
            .mapNotNull { (key, tasks) ->
                priority.firstOrNull { status -> tasks.any { it.status == status } }
                    ?.let { key to it }
            }
            .toMap()
    }
    // v0.4.23 (Bos): checklist tes otomatis per proyek dari
    // laporan grup ini saja — proyek/grup lain checklistnya
    // sendiri. Lolos (laporan status lolos/selesai/terverifi-
    // kasi, atau Bos ketuk itemnya) = hilang, sisa belum saja.
    // Laporan baru judul sama sesudah Bos ketuk lolos = item
    // muncul lagi (siklus tes baru).
    val checklistPassedPrefs = remember {
        context.getSharedPreferences(
            "elixir_checklist_passed", android.content.Context.MODE_PRIVATE,
        )
    }
    val checklistPassed = remember(group.id) {
        androidx.compose.runtime.mutableStateMapOf<String, Long>().apply {
            checklistPassedPrefs.all.forEach { (k, v) ->
                if (k.startsWith(group.id + "|") && v is Long) {
                    put(k.removePrefix(group.id + "|"), v)
                }
            }
        }
    }
    val checklistItems by produceState<List<ChecklistItem>>(
        emptyList(), messages, hiddenTaskIds, group.id, accounts, agents,
    ) {
        value = withContext(Dispatchers.Default) {
            parseChecklistItems(messages, group.name, hiddenTaskIds) { raw ->
                displayMemberLabel(raw)
            }
        }
    }
    val checklistRemaining = checklistItems.filter { item ->
        item.status != "lolos" &&
            (checklistPassed[item.key] ?: 0L) < item.epochMs
    }
    fun markChecklistPassed(item: ChecklistItem) {
        val now = System.currentTimeMillis()
        checklistPassed[item.key] = now
        checklistPassedPrefs.edit()
            .putLong(group.id + "|" + item.key, now).apply()
    }
    // v0.4.8 (Bos): MVP hari ini di kanan panel Kerja —
    // kontribusi dihitung dari laporan format kerja/progres/
    // roadmap/jadwal HARI INI per anggota (selesai bobot 2,
    // laporan lain 1), biar kelihatan siapa peran terbanyak /
    // paling capek hari ini buat apresiasi.
    val todayContributions by produceState<List<Pair<String, Int>>>(
        emptyList(), messages, memberLabels, roadmapTasks, accounts, agents,
    ) {
        value = withContext(Dispatchers.Default) {
        // v0.4.57 (Bos): MVP mingguan otomatis — jendela
        // 7 hari terakhir (hari ini + 6 hari sebelumnya).
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -6)
        }.timeInMillis
        val counts = linkedMapOf<String, Pair<String, Int>>()
        fun addContribution(rawLabel: String, points: Int) {
            val label = displayMemberLabel(rawLabel.trim())
            if (label.isBlank()) return
            val key = canonicalMemberKey(label)
            val old = counts[key]
            counts[key] = (old?.first ?: label) to ((old?.second ?: 0) + points)
        }
        memberLabels.forEach { addContribution(it, 0) }
        roadmapTasks.forEach { addContribution(it.owner, 0) }
        messages.filter { it.epochMs >= startOfDay }.forEach { message ->
            val sender = displayMemberLabel(message.senderLabel)
            message.text.lines().forEach { rawLine ->
                val line = rawLine.trim()
                val lower = line.lowercase()
                when {
                    lower.startsWith("[roadmap]") ||
                        lower.startsWith("[jadwal]") -> {
                        val parts = line.substringAfter(']')
                            .split('|').map { it.trim() }
                        addContribution(
                            parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                                ?: sender,
                            1,
                        )
                    }
                    lower.startsWith("[progres]") ||
                        lower.startsWith("[kerja]") -> {
                        val parts = line.substringAfter(']')
                            .split('|').map { it.trim() }
                        val noIdx = parts.indexOfFirst { part ->
                            part.filter { it.isDigit() }.isNotEmpty() &&
                                part.all {
                                    it.isDigit() || it == '.' ||
                                        it == ')' || it == ' '
                                }
                        }
                        val owner = if (noIdx > 0) parts[0] else sender
                        val status = normTaskStatus(parts.lastOrNull() ?: "")
                        addContribution(
                            owner,
                            if (status == "selesai") 2 else 1,
                        )
                    }
                    // v0.4.23 (Bos): [kontribusi] nama | proyek
                    // | tugas | bukti | status | poin ikut
                    // dihitung MVP hari ini pakai poinnya.
                    lower.startsWith("[kontribusi]") -> {
                        val parts = line.substringAfter(']')
                            .split('|').map { it.trim() }
                        val poin = parts.lastOrNull()
                            ?.filter { it.isDigit() }?.toIntOrNull()
                            ?.takeIf {
                                parts.last().all { c ->
                                    c.isDigit() || c == '.' || c == ' '
                                }
                            }
                        addContribution(
                            parts.firstOrNull()?.takeIf { it.isNotBlank() }
                                ?: sender,
                            poin?.coerceIn(0, 10) ?: if (
                                checklistStatus(
                                    parts.getOrNull(parts.size - 2) ?: "",
                                ) == "lolos"
                            ) {
                                2
                            } else {
                                1
                            },
                        )
                    }
                }
            }
            val lowerAll = message.text.lowercase()
            if (message.senderId.startsWith("bridge:") &&
                listOf("progres:", "jadi:", "stuck:", "gagal:")
                    .any { it in lowerAll }
            ) {
                addContribution(sender, if ("jadi:" in lowerAll) 2 else 1)
            }
        }
        counts.values.sortedWith(
            compareByDescending<Pair<String, Int>> { it.second }
                .thenBy { it.first.lowercase() }
        )
        }
    }
    // v0.4.10+v0.4.31 (Bos): MVP dapet titel emas selama
    // seminggu — pemegang MVP hari ini disimpan per proyek
    // (grup) 7 hari. Border emas di list MVP DAN border
    // chat pemegang titel (Bos: border chat MVP hilang,
    // balikin). Panel MVP di header (v0.4.12).
    val mvpPrefs = remember {
        context.getSharedPreferences(
            "elixir_mvp_title", android.content.Context.MODE_PRIVATE,
        )
    }
    var mvpTitleLabel by remember(group.id) {
        mutableStateOf(
            mvpPrefs.getString("label_" + group.id, null)?.takeIf {
                mvpPrefs.getLong("expiry_" + group.id, 0L) >
                    System.currentTimeMillis()
            }
        )
    }
    LaunchedEffect(todayContributions) {
        val top = todayContributions.firstOrNull()
            ?.takeIf { it.second > 0 }?.first
        if (top != null &&
            canonicalMemberKey(top) !=
                canonicalMemberKey(mvpTitleLabel ?: "")
        ) {
            mvpPrefs.edit()
                .putString("label_" + group.id, top)
                .putLong(
                    "expiry_" + group.id,
                    System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000,
                )
                .apply()
            mvpTitleLabel = top
        }
    }
    fun isMvpTitle(rawLabel: String): Boolean {
        val key = canonicalMemberKey(displayMemberLabel(rawLabel))
        // v0.4.31 (Bos): MVP hari ini langsung dapet border
        // chat emas, tidak nunggu titel tersimpan ke-update.
        val todayTop = todayContributions.firstOrNull()
            ?.takeIf { it.second > 0 }?.first
        return (todayTop != null &&
            key == canonicalMemberKey(todayTop)) ||
            (mvpTitleLabel != null &&
                key == canonicalMemberKey(mvpTitleLabel!!))
    }
    fun taskStatusColor(status: String): Color = when (status) {
        // v0.4.52 (Bos): lampu hijau selesai, kuning berjalan,
        // merah kosong/stuk, abu belum.
        "selesai" -> Color(0xFF22C55E)
        "berjalan" -> Color(0xFFF59E0B)
        "kosong", "stuk" -> Color(0xFFEF4444)
        "gagal" -> Color.Black
        "belum" -> Color(0xFF9CA3AF)
        else -> Color(0xFFA78BFA)
    }
    // Kelap-kelip lampu PP + pil tugas (satu denyut bersama).
    val lampPulse = androidx.compose.animation.core.rememberInfiniteTransition(
        label = "roadmapLampPulse",
    ).animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                durationMillis = 650,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            ),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "roadmapLampAlpha",
    )
    fun lastActiveText(epochMs: Long?): String {
        if (epochMs == null) return ""
        val diffMin = ((System.currentTimeMillis() - epochMs) / 60000L).coerceAtLeast(0)
        return when {
            diffMin < 1 -> "baru saja"
            diffMin < 60 -> "${diffMin}m"
            diffMin < 24 * 60 -> "${diffMin / 60}j"
            else -> "${diffMin / (24 * 60)}h"
        }
    }
    fun toggleSelect(msg: LocalGroupMessage) {
        selectedIds = if (msg.id in selectedIds) selectedIds - msg.id else selectedIds + msg.id
    }
    fun copyMessages(toCopy: List<LocalGroupMessage>) {
        if (toCopy.isEmpty()) return
        val text = if (toCopy.size == 1) BridgeQuote.displayText(toCopy.first().text)
        else toCopy.joinToString("\n") { "${displayMemberLabel(it.senderLabel)}: ${BridgeQuote.displayText(it.text)}" }
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "Pesan disalin", Toast.LENGTH_SHORT).show()
    }
    // Target lompat + sorot emas sesaat pada pesan tujuan.
    var jumpTarget by remember { mutableStateOf(scrollToMessageId) }
    var highlightId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scrollToMessageId) {
        if (scrollToMessageId != null) jumpTarget = scrollToMessageId
    }
    LaunchedEffect(jumpTarget, shownMessages, windowedMessages) {
        val target = jumpTarget ?: return@LaunchedEffect
        val index = shownMessages.indexOfFirst { it.id == target }
        if (index >= 0) {
            // Target di luar jendela render: perluas dulu,
            // riwayat tidak ada yang dibuang.
            val needed = shownMessages.size - index
            if (needed > renderWindow) {
                renderWindow = needed
                return@LaunchedEffect
            }
            listState.scrollToItem(
                index - hiddenOlderCount +
                    if (hiddenOlderCount > 0) 1 else 0,
            )
            highlightId = target
            jumpTarget = null
            onScrollToMessageConsumed()
        }
    }
    // Bila id target tidak ada di daftar (pesan belum termuat),
    // jangan gantung selamanya: 5 detik lalu kembali ke bawah.
    LaunchedEffect(jumpTarget) {
        if (jumpTarget == null) return@LaunchedEffect
        delay(5000)
        if (jumpTarget != null) {
            jumpTarget = null
            onScrollToMessageConsumed()
        }
    }
    LaunchedEffect(highlightId) {
        val id = highlightId ?: return@LaunchedEffect
        delay(2500)
        if (highlightId == id) highlightId = null
    }
    // Scroll bawah hanya saat pesan TERAKHIR berubah (pesan
    // baru / pertama buka), bukan saat jendela diperluas ke
    // pesan lama.
    LaunchedEffect(windowedMessages.lastOrNull()?.id) {
        if (jumpTarget == null && windowedMessages.isNotEmpty()) {
            listState.scrollToItem(
                windowedMessages.lastIndex +
                    if (hiddenOlderCount > 0) 1 else 0,
            )
        }
    }
    // Keyboard ala Muse Multi v1.9.205: edge-to-edge membuat
    // adjustResize di Manifest diabaikan, jadi inset IME dipakai
    // LANGSUNG sebagai translationY (geser visual, tanpa resize /
    // reflow). Daftar pesan tidak lompat; scroll ke pesan terbaru
    // saat keyboard dibuka. Dipakai di Box isi chat di bawah.
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    LaunchedEffect(imeBottomPx) {
        if (jumpTarget == null && imeBottomPx > 0 && windowedMessages.isNotEmpty()) {
            listState.scrollToItem(
                windowedMessages.lastIndex +
                    if (hiddenOlderCount > 0) 1 else 0,
            )
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupHeaderSection(part: Int = 0) {
        // Header kaca — SATU BARIS ala Muse Multi (v0.1.8):
        // kembali + PP grup + Nama + Rincian (tepat tengah vertikal)
        // + ikon cari + gerigi. Toggle Tanya Jawab pindah ke panel
        // kontrol (dibuka lewat gerigi), bukan di header lagi.
        // Satu layar NfdGroupChat ini dipakai semua grup.
        // part: 0=semua (samping), 1=header atas saja,
        // 2=bar Tugas saja (mode bawah, melayang transparan).
        if (part != 2) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
        // v0.3.26 (Bos): nama + rincian grup tepat tengah layar
        // persis — overlay full-width di tengah header, bukan
        // kolom Row yang digeser isi kiri/kanan (spacer
        // penyeimbang v0.3.22 tidak cukup). Ikon kiri/kanan
        // tetap di Row di bawah overlay dan tetap bisa
        // diketuk: overlay judul tidak punya clickable.
        Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Spek drawer: logo api 34 (ketuk = balik ke daftar
            // Grup), nama->rincian teks tengah, tanpa foto grup
            // tengah, tanpa tombol kembali.
            GlassCircleButton(onClick = onBack) {
                FlameGlyph(open = false)
            }
            Spacer(modifier = Modifier.weight(1f))
            // v0.1.8: warna ikon cari + gerigi NGIKUT DYNAMIC — sama
            // seperti ikon dock: aktif = p.gold (aksen dinamis saat
            // Tema Warna Dinamis nyala, emas Kaca Elegan saat mati);
            // nonaktif = p.gold 55% saat dynamic, p.inkSoft saat mati.
            val dynamicIcons = lab.dynamicTheme && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val iconTintIdle = if (dynamicIcons) p.gold.copy(alpha = 0.55f) else p.inkSoft
            // v0.3.62: titik indikator + dotPulse kondisional
            // lama dibuang (sudah tidak dipakai sejak tombol
            // Tugas v0.3.60; rememberInfiniteTransition di dalam
            // if ikut jalur crash snapshot Compose).
            // v0.3.61 (Bos): tombol Tugas disejajarkan presisi
            // sama ikon pencarian + pengaturan — satu baris,
            // titik tengah vertikal sama persis (42dp), jarak
            // rapat seragam 4dp, gerigi tetap paling kanan.
            // Ngga ada tugas belum selesai = tombol Tugas
            // hilang total tanpa sisa ruang kosong.
            // Border tombol Tugas statis, jangan kelap-kelip.
                // v0.1.8: ikon PENCARIAN di header chat grup.
                Box(
                    modifier = Modifier
                        .size(ElixirSpec.GlassCircle)
                        .clickable {
                            if (chatSearchOpen) chatQuery = ""
                            chatSearchOpen = !chatSearchOpen
                            if (chatSearchOpen) {
                                showTaskDialog = false
                                showMvpPanel = false
                                controlsOpen = false
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_search),
                        contentDescription = if (chatSearchOpen) "Tutup pencarian" else "Cari di grup ini",
                        tint = if (chatSearchOpen) p.gold else iconTintIdle,
                        modifier = Modifier.size(22.dp),
                    )
                }
                // v0.1.8: ikon seting (gerigi) di header —
                // ketuk untuk buka/tutup kontrol grup.
                Box(
                    modifier = Modifier
                        .size(ElixirSpec.GlassCircle)
                        .clickable {
                                controlsOpen = !controlsOpen
                                if (controlsOpen) {
                                    showTaskDialog = false
                                    showMvpPanel = false
                                    chatSearchOpen = false
                                    chatQuery = ""
                                    profileLabel = null
                                    detailOpen = false
                                }
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dz_gear),
                        contentDescription = if (controlsOpen) "Tutup kontrol grup" else "Buka kontrol grup",
                        tint = if (controlsOpen) p.gold else iconTintIdle,
                        modifier = Modifier.size(22.dp),
                    )
                }
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                // Ruang ikon kiri (api) + kanan (cari + gerigi)
                // supaya judul panjang tidak menimpa ikon;
                // padding simetris, titik tengah tetap tengah
                // layar.
                .padding(horizontal = 104.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // v0.1.29 (Bos): header grup DM tampil PP anggota.
                val headerPhotoRevision = com.you.ai.ProfilePhotoStore.revision
                val headerPhoto = remember(headerPhotoRevision, group.name, group.id) {
                    com.you.ai.ProfilePhotoStore.get(context, "grup-${group.id}")
                        ?: com.you.ai.ProfilePhotoStore.get(context, group.name)
                }
                // v0.4.29 (Bos CF819): PP grup di header selalu
                // tampil konsisten — foto grup valid tampil
                // fotonya, belum ada/berkas basi tampil logo
                // grup (bukan inisial "YO"). Ketuk PP = ganti
                // foto grup, sama seperti menu kartu grup.
                if (headerPhoto != null && !group.name.equals("ELIXIR", ignoreCase = true)) {
                    AccountAvatar(account = null, label = group.name, size = 26.dp,
                        ringColor = p.edgeSoft, showRing = false,
                        uriOverride = headerPhoto,
                        onClick = { onChangeGroupPhoto(group) },
                        photoKey = if (com.you.ai.ProfilePhotoStore.get(context, "grup-${group.id}") != null)
                            "grup-${group.id}" else null)
                } else {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clickable { onChangeGroupPhoto(group) },
                        contentAlignment = Alignment.Center,
                    ) {
                        DefaultGroupLogo(size = 26.dp)
                    }
                }
                Text(
                    modifier = Modifier.clickable { detailOpen = true },
                    text = group.name,
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                    fontSize = 15.68.sp, color = p.ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            // v0.1.51: bawah nama chat — sedang bekerja (titik
            // animasi) menggantikan baris anggota selama ada
            // anggota bekerja, balik normal begitu selesai.
            Text(
                text = if (anyoneWorking) {
                    val who = when {
                        workingLabels.isEmpty() -> ""
                        workingLabels.size == 1 -> "${workingLabels.first()} "
                        workingLabels.size == 2 ->
                            "${workingLabels[0]} & ${workingLabels[1]} "
                        else -> "${workingLabels.first()} +${workingLabels.size - 1} anggota "
                    }
                    "● ${who}sedang bekerja" + ".".repeat(workingDotTick)
                } else {
                    "$memberCount · ${when (group.transportMode) { "cloudflare" -> "Cloudflare"; else -> "Supabase" }} · ${if (group.qaMode) "Tanya Jawab aktif" else "Tanya Jawab mati"}"
                },
                fontFamily = NeueEinstellung, fontSize = 10.88.sp,
                color = if (anyoneWorking) p.gold else p.inkSoft,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        }
        }
        }
        if (part != 1) {
        // v0.4.21 (Bos): pin di bawah header, tombol Tugas/MVP
        // otomatis di bawah pin. Bar pesan dipin (ala Muse Multi): ketuk = lompat ke pesan
        // itu + sorot; Lepas = cabut pin.
        // v0.4.15 (Bos): permukaan glass seperti kaca lain — dulu
        // hazeChild tint glassSoft tipis + abaikan materialMode,
        // tampil kotak hitam solid opak. nfdGlass = blur Haze
        // latar + tint kaca ikut Glass Lab/material, border tipis.
        pinnedMsg?.let { pin ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .nfdGlass(RoundedCornerShape(16.dp), p.glass)
                    .clickable { jumpTarget = pin.messageId }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = "📌", fontSize = 14.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pesan dipin • ${pin.label}",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp, color = MemberNameLavender,
                    )
                    Text(
                        // v0.4.4 (Bos): @tag di pin sama — "@"
                        // sembunyi, nama warna dynamic.
                        text = mentionAnnotated(pin.text.ifBlank {
                            if (pin.attachmentName.isNotBlank())
                                (if (pin.attachmentMime.startsWith("video/")) "🎬 " else "📎 ") + pin.attachmentName
                            else "(lampiran)"
                        } + if (pin.text.isNotBlank() && pin.attachmentName.isNotBlank())
                            " • 📎 " + pin.attachmentName else ""),
                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "Lepas",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp, color = p.gold,
                    modifier = Modifier
                        .clickable {
                            onSendMarkerText(TeamStore.unpinMessage(context, group.name))
                            onSendMarkerText("📌 Pin dilepas oleh Bos.")
                            pinTick++
                        }
                        .padding(6.dp),
                )
            }
        }
        // v0.3.71 (Bos): tombol Tugas pindah gantiin chip
        // anggota yang dibuang — baris di bawah header.
        val hasAnyTask =
            roadmapTasks.any { it.status != "selesai" }
        // v0.4.12 (Bos): bar header tampil juga buat pil MVP
        // walau lagi tidak ada tugas berjalan.
        val mvpTop = todayContributions.firstOrNull()
            ?.takeIf { it.second > 0 }
        if (true) { // v0.4.33 pil Note selalu tampil
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // v0.4.39 (Bos): bar tengah transparan —
                    // hanya pil Tugas/Note/MVP yang dikasih BG
                    // utama opak + tint, biar pilnya kelihatan
                    // dan tengahnya tembus.
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {

                val headerTaskStatus = listOf(
                    "berjalan", "stuk", "gagal",
                ).firstOrNull { status ->
                    roadmapTasks.any { it.status == status }
                }
                // v0.3.62 (Bos): indikator abu "belum"
                // dihapus — cuma tugas belum = warna Dynamic.
                val headerTaskColor = headerTaskStatus
                    ?.let { taskStatusColor(it) } ?: p.btn
                if (hasAnyTask) {
                Box(
                    modifier = Modifier
                        // v0.3.69 (Bos): sejajar pencarian +
                        // pengaturan, border statis aja
                        // (tidak kelap-kelip).
                        .height(32.dp)
                        .clip(RoundedCornerShape(999.dp))
                        // v0.4.0 (Bos): border navy pil Tugas
                        // dihapus, BG pil tipis tetap.
                        // v0.3.92 (Bos): mode bawah saja —
                        // bar Tugas transparan, pil Tugasnya
                        // doang yang dikasih BG. Mode samping
                        // tetap transparan seperti v0.3.91.
                        // v0.4.18 (Bos): pil Tugas dikasih BG,
                        // pilnya saja (bar tetap transparan).
                        // v0.4.29 (Bos CF818): background pil
                        // seperti BG utama (p.bgEnd opak) di
                        // bawah tint, biar kelihatan dan teks
                        // chat di belakang tidak tembus ke pil;
                        // tengah bar tetap transparan.
                        // v0.4.57 (Bos): BG pil Tugas warna BG utama + border lavender.
                        .background(p.bgEnd, RoundedCornerShape(999.dp))
                        .border(1.dp, Color(0xFFA78BFA), RoundedCornerShape(999.dp))
                        .clickable {
                            // v0.3.62 (Bos): tombol Tugas
                            // ditekan keluar 2 panel — panel
                            // roadmap + panel kontrol/pencarian
                            // eksklusif, yang tampil 1 saja.
                            showTaskDialog = !showTaskDialog
                            if (showTaskDialog) {
                                showMvpPanel = false
                                showChecklistPanel = false
                                controlsOpen = false
                                chatSearchOpen = false
                                chatQuery = ""
                                profileLabel = null
                                detailOpen = false
                            }
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Tugas",
                        fontFamily = NeueEinstellung,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = Color(0xFFA78BFA),
                        maxLines = 1,
                    )
                }
                }
                // v0.4.23 (Bos): pil Tes sejajar Tugas — angka
                // sisa checklist yang belum lolos, otomatis
                // berubah dari laporan room. v0.4.33 (Bos):
                // pil Note SELALU tampil, bersih = Note saja tanpa simbol (Bos).
                if (true) {
                    if (hasAnyTask) Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            // v0.4.34 (Bos): BG pil Note seperti pil lainnya
                            // opak seperti BG utama + tint hijau.
                            // v0.4.57 (Bos): BG pil Note warna BG utama + border lavender.
                            .background(p.bgEnd, RoundedCornerShape(999.dp))
                            .border(1.dp, Color(0xFFA78BFA), RoundedCornerShape(999.dp))
                            .clickable {
                                showChecklistPanel = !showChecklistPanel
                                if (showChecklistPanel) {
                                    showTaskDialog = false
                                    showMvpPanel = false
                                    controlsOpen = false
                                    chatSearchOpen = false
                                    chatQuery = ""
                                    profileLabel = null
                                    detailOpen = false
                                }
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (checklistRemaining.isEmpty()) {
                                "Note"
                            } else {
                                "Note ${checklistRemaining.size}"
                            },
                            fontFamily = NeueEinstellung,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = Color(0xFFA78BFA),
                            maxLines = 1,
                        )
                    }
                }
                // v0.4.17 (Bos): pil MVP pojok kanan header,
                // teksnya "MVP" saja biar tidak ketimpa chat —
                // ketuk = list MVP hari ini + progress bar
                // kontribusi. v0.4.39 (Bos): border pil MVP
                // dibuang, border chat MVP tetap.
                if (mvpTop != null || mvpTitleLabel != null) {
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            // v0.4.29 (Bos CF818): BG pil MVP
                            // opak seperti BG utama + tint emas,
                            // tengah bar tetap transparan.
                            // v0.4.57 (Bos): BG pil MVP warna BG utama + border oranye.
                            .background(p.bgEnd, RoundedCornerShape(999.dp))
                            .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(999.dp))
                            .clickable {
                                showMvpPanel = !showMvpPanel
                                if (showMvpPanel) {
                                    showTaskDialog = false
                                    showChecklistPanel = false
                                    controlsOpen = false
                                    chatSearchOpen = false
                                    chatQuery = ""
                                    profileLabel = null
                                    detailOpen = false
                                }
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "MVP",
                            fontFamily = NeueEinstellung,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = Color(0xFFF59E0B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        // v0.4.12 (Bos): list MVP di header — dibuka dari pil
        // MVP emas di bar header, bukan kanan panel Kerja.
        if (showMvpPanel) {
            // v0.4.24 (Bos): panel MVP kecil sempit 220dp
            // nempel kanan di bawah pil MVP, rapat, space
            // kosong dibuang — bukan lebar penuh.
            Column(
                modifier = Modifier
                    .align(Alignment.End)
                    .width(220.dp)
                    .padding(end = 10.dp, top = 3.dp, bottom = 3.dp)
                    .nfdGlass(RoundedCornerShape(14.dp), p.glass)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                                // v0.4.9 (Bos): titel MVP jelas
                                // per proyek (grup ini), angka
                                // kontribusi format x/total tugas.
                                val totalContribution =
                                    todayContributions.sumOf { it.second }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        "Minggu ini $totalContribution tugas",
                                        fontFamily = NeueEinstellung,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = p.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        "selesai",
                                        fontFamily = NeueEinstellung,
                                        fontSize = 9.sp,
                                        color = p.inkSoft,
                                        maxLines = 1,
                                    )
                                    // v0.4.30 (Bos): tombol ✕ panel
                                    // MVP dibuang — nutup cukup
                                    // ketuk pil MVP lagi.
                                }
                                val maxContribution = todayContributions
                                    .maxOfOrNull { it.second }
                                    ?.coerceAtLeast(1) ?: 1
                                if (todayContributions.all { it.second == 0 }) {
                                    Text(
                                        "Belum ada laporan minggu ini.",
                                        fontFamily = NeueEinstellung,
                                        fontSize = 11.sp,
                                        color = p.inkSoft,
                                    )
                                }
                                todayContributions.forEachIndexed { index, (label, count) ->
                                    val isMvp = index == 0 && count > 0
                                    // v0.4.16 (Bos): border emas di
                                    // list MVP ini saja — MVP hari
                                    // ini / pemegang titel seminggu.
                                    val barColor = if (isMvp) {
                                        Color(0xFFF59E0B)
                                    } else {
                                        p.btn
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        // v0.4.57 (Bos): border baris
                                        // nomor 1 panel MVP dihapus
                                        // (border chat MVP tetap).
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                    ) {
                                        // v0.4.19 (Bos): titik kelap-kelip,
                                        // tanpa progress bar.
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .graphicsLayer {
                                                    alpha = if (count > 0) {
                                                        lampPulse.value
                                                    } else 0.25f
                                                }
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(
                                                    barColor,
                                                    RoundedCornerShape(999.dp),
                                                ),
                                        )
                                        Text(
                                            text = "${index + 1}",
                                            fontFamily = NeueEinstellung,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.sp,
                                            color = if (isMvp) barColor else p.inkSoft,
                                            modifier = Modifier.width(14.dp),
                                        )
                                        AccountAvatar(
                                            account = accountForMemberLabel(
                                                accounts, label, agents, memberAliases,
                                            ),
                                            label = label,
                                            size = 16.dp,
                                            ringColor = p.edgeSoft,
                                            showRing = false,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text(
                                                    text = label,
                                                    fontFamily = NeueEinstellung,
                                                    fontWeight = if (isMvp) {
                                                        FontWeight.SemiBold
                                                    } else {
                                                        FontWeight.Normal
                                                    },
                                                    fontSize = 11.sp,
                                                    color = if (isMvp) barColor else p.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = "$count", // v0.4.19 angka tugas saja, otomatis berubah
                                                    fontFamily = NeueEinstellung,
                                                    fontSize = 11.sp,
                                                    color = p.inkSoft,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
            }
        }

        // v0.4.23 (Bos): panel checklist tes otomatis per
        // proyek di header — dibuka dari pil Tes, sisa belum
        // lolos saja, ketuk item = lolos lalu hilang.
        if (showChecklistPanel) {
            ChecklistTesPanel(
                items = checklistRemaining,
                pulseAlpha = lampPulse,
                onPass = { item -> markChecklistPassed(item) },
            )
        }

        // v0.1.8: BARIS CHIP ANGGOTA di bawah header (ala screenshot
        // M-muse Velix) — scroll horizontal, satu chip per anggota:
        // nama + waktu aktif terakhir (+ peran emas bila ada, misal
        // "senior"). Ketuk chip = sisipkan @nama ke composer.
        // v0.4.20: chip urut paling baru aktif di depan; refreshTick
        // (5 detik) ikut kunci remember supaya label waktu aktif
        // menua sendiri tanpa reopen, dan pesan baru langsung
        // menggeser chip pengirimnya ke depan.
        val chipMembers = remember(memberLabels, lastActiveByLabel, roleByLabel, bosLabel, memberAliases, refreshTick) {
            memberLabels
                .map { raw ->
                    val label = displayMemberLabel(raw)
                    // v0.4.42: waktu aktif ikut alias nama lama
                    // sesudah rename kontak, tidak hilang.
                    val epoch = (listOfNotNull(
                        lastActiveByLabel[canonicalMemberKey(raw)],
                        if (canonicalMemberKey(raw) == canonicalMemberKey(bosLabel))
                            lastActiveByLabel[canonicalMemberKey("Kamu")] else null,
                    ) + lastActiveByLabel.entries
                        .filter { displayMemberLabel(it.key) == label }
                        .map { it.value }).maxOrNull()
                    Triple(label, epoch, roleByLabel[canonicalMemberKey(label)] ?: "")
                }
                .distinctBy { canonicalMemberKey(it.first) }
                .sortedWith(
                    compareByDescending<Triple<String, Long?, String>> { it.second ?: -1L }
                        .thenBy { it.first.lowercase() }
                )
                .map { (label, epoch, role) -> Triple(label, lastActiveText(epoch), role) }
        }
        if (showMemberChips && chipMembers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chipMembers.forEach { (label, activeText, role) ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                                    blurRadius = lab.blurDpEfektif.dp
                                    // v0.1.12: opasitas chip anggota ikut "Opasitas kaca".
                                    backgroundColor = lab.scaledGlassAlpha(p.glassSoft)
                                    noiseFactor = 0.03f
                                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                                } else Modifier.background(lab.scaledGlassAlpha(p.glassSoft), RoundedCornerShape(999.dp))
                            )
                            // v0.3.5: ketuk chip = kartu profil
                            // (ubah gelar di sana); Mention ada di kartu.
                            .clickable { profileLabel = label }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        // v0.4.43 (Bos: "Keknya lebih bagus kalo
                        // di situ nama di ganti PP mreka"): chip
                        // tampil PP anggota menggantikan teks
                        // nama, dari sumber PP yang sama jadi
                        // otomatis ikut berubah; waktu + gelar
                        // tetap, ketuk chip tetap kartu profil.
                        // v0.3.56 (Bos): lampu kelap-kelip di atas
                        // PP anggota sesuai progres tugasnya.
                        Box {
                            AccountAvatar(
                                account = accountForMemberLabel(accounts, label, agents, memberAliases),
                                label = label,
                                size = 22.dp,
                                ringColor = p.edgeSoft,
                                showRing = false,
                            )
                            memberTaskStatus[canonicalMemberKey(label)]?.let { status ->
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 2.dp, y = (-2).dp)
                                        .size(9.dp)
                                        .graphicsLayer { alpha = lampPulse.value }
                                        .clip(CircleShape)
                                        .background(taskStatusColor(status))
                                        )
                            }
                        }
                        if (activeText.isNotBlank()) {
                            Text(
                                text = activeText,
                                fontFamily = NeueEinstellung, fontSize = 12.sp,
                                color = Color(0xFFFF2D2D), maxLines = 1,
                            )
                        }
                        // v0.3.60 (Bos): gelar di header
                        // disembunyikan — chip anggota cuma
                        // PP + lampu + waktu aktif.
                    }
                }
            }
        }
        // Kolom pencarian — hanya muncul setelah ikon cari di
        // header diklik (ala video M-muse Velix).
        if (chatSearchOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NfdField(
                    value = chatQuery,
                    onValueChange = { chatQuery = it },
                    placeholder = "Cari di grup ini",
                    leadingIcon = painterResource(R.drawable.ic_dz_search),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupControlsSection() {
        // v0.1.8 (koreksi): panel kontrol DISEMBUNYIKAN — tidak
        // tampil di halaman chat grup. Dibuka lewat ikon gerigi di
        // header (sejajar avatar grup); ketuk lagi untuk tutup.
        // Isi kontrol sama persis, hanya tersusun lebih rapat.
        if (controlsOpen) {
        // v0.4.18 (Bos 15:51): panel kontrol wajib punya permukaan
        // glass rata seperti panel lain — dulu Column polos tanpa
        // latar, teks kontrol melayang bercampur pesan di
        // belakangnya. nfdGlass = blur lembut + tint kaca ikut
        // Glass Lab/material, border tipis (sama bar pesan dipin).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .nfdGlass(RoundedCornerShape(16.dp), p.glass)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // v0.3.60 (Bos): Tanya Jawab + Jalur kirim satu
            // baris, perampingan panel kontrol.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Tanya Jawab", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.ink, maxLines = 1)
                PillSwitch(
                    checked = group.qaMode,
                    onCheckedChange = onToggleQa,
                )
                if (group.privateAccountId == null) {
                    Spacer(modifier = Modifier.weight(1f))
                    listOf("Supabase" to "supabase", "Cloudflare" to "cloudflare").forEach { (label, mode) ->
                        NfdChip(
                            text = label,
                            on = group.transportMode == mode,
                            onClick = { onSetTransportMode(mode) },
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Putaran relay", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NfdChip(text = "−", on = false, onClick = {
                        onSetRelayRounds((group.relayRounds - 1).coerceIn(1, 10))
                    })
                    Text(
                        text = "${group.relayRounds}×",
                        fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.ink,
                        modifier = Modifier.width(36.dp),
                        textAlign = TextAlign.Center,
                    )
                    NfdChip(text = "+", on = false, onClick = {
                        onSetRelayRounds((group.relayRounds + 1).coerceIn(1, 10))
                    })
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Mode Otomatis", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
                NfdButton(
                    text = if (autoRunning) "Berhenti Otomatis" else "Jalankan Otomatis",
                    onClick = { if (autoRunning) onStopAutoMode() else onStartAutoMode() },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                NfdField(
                    value = qaTopic,
                    onValueChange = { qaTopic = it },
                    placeholder = "Topik Mode Tanya Jawab…",
                    modifier = Modifier.weight(1f),
                )
                NfdButton(text = "Jalankan Tanya Jawab", onClick = {
                    onRunQa(qaTopic.ifBlank { "topik grup" })
                    qaTopic = ""
                })
            }
            }
        }
        if (relayRunning) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = relayStatusText.ifBlank { "Rotasi berjalan…" },
                    fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                    modifier = Modifier.weight(1f),
                )
                NfdButton(text = "Berhenti", onClick = onStopRelay)
            }
        }
        // v0.1.8: POLLING AKTIF di grup ini — kartu kaca per polling
        // (dari TeamStore, ikut marker anggota lain): pertanyaan +
        // pilihan yang bisa diketuk untuk vote, jumlah + bilah suara.
        if (polls.isNotEmpty()) {
            // v0.4.38 (Bos: panel vote pindah ke tengah): panel
            // kecil ringkas di tengah horizontal layar, isi sama.
            // v0.4.50 (Bos): panel vote tetap tengah tapi ambil
            // tinggi alaminya penuh di layout — tanpa cap/scroll
            // yang bikin panel menimpa pesan di bawahnya dan
            // menyisakan ruang kosong. Pesan berikutnya mulai
            // sesudah panel dengan jarak normal.
            Column(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(272.dp)
                    .padding(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                polls.forEach { poll ->
                    GlassCard(
                        shape = RoundedCornerShape(16.dp),
                        // v0.4.21: tekan lama kartu = hapus poling.
                        modifier = Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = { buzzLongPress(buzzCtx); pollToDelete = poll },
                        ),
                    ) {
                        // v0.4.25 (Bos: "Kegedean panel poling" + "Ikon poling
                        // hapus ajh"): kartu ringkas, ikon survey dihapus
                        // tanpa pengganti, pertanyaan judul di atas label.
                        // v0.4.22 (Bos kirim gambar poling gaya
                        // Telegram Quiz "Bikin kekgini"): judul besar,
                        // label Poling + avatar pemilih bertumpuk,
                        // persen kiri + teks opsi + bar tipis di
                        // bawah teks, "Lihat hasil" di bawah. Tetap
                        // tema gelap glass Elixir, tanpa confetti,
                        // Bos tidak bisa vote, tekan lama hapus.
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = poll.question.ifBlank { "Pertanyaan" },
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                fontSize = 14.sp, color = p.ink,
                            )
                            poll.options.forEach { opt ->
                                // Persen berdasar anggota (memberCount).
                                val fraction = (opt.votes.toFloat() / memberCount.coerceAtLeast(1))
                                    .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = {},
                                            onLongClick = { buzzLongPress(buzzCtx); pollToDelete = poll },
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = opt.text,
                                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp, color = p.ink,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                        // v0.4.28 (Bos, simulasi final): avatar
                                        // pemilih bertumpuk di kanan samping
                                        // persen, di atas bar (bukan di dalam
                                        // bar), maks 3; persen saja, angka
                                        // jumlah suara dibuang.
                                        if (opt.voters.isNotEmpty()) {
                                            Row {
                                                opt.voters.distinct().take(3).forEachIndexed { vi, voter ->
                                                    AccountAvatar(
                                                        account = accountForMemberLabel(accounts, voter, agents, memberAliases),
                                                        label = displayMemberLabel(voter),
                                                        size = 16.dp,
                                                        ringColor = p.edgeSoft,
                                                        modifier = Modifier.offset(x = (-5 * vi).dp),
                                                        showRing = false,
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${(fraction * 100).toInt()}%",
                                            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp, color = p.ink,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                            modifier = Modifier.width(40.dp),
                                        )
                                    }
                                    // Bar tipis/kecil di bawah opsi.
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(lab.scaledGlassAlpha(p.glassSoft)),
                                    ) {
                                        if (fraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(fraction)
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (lab.dynamicTheme) p.ok else p.gold),
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "Lihat hasil",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp, color = p.gold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { pollResultsFor = poll }
                                    .padding(vertical = 0.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupMessagesListSection() {
        // v0.4.19 (Bos): tanda antre live — state antrean relay
        // diobservasi, bubble berubah sendiri begitu terkirim.
        val pendingRuns by com.you.ai.RelayRunStore.pendingRuns
            .collectAsState()
        androidx.compose.runtime.LaunchedEffect(Unit) {
            com.you.ai.RelayRunStore.refreshPending(context)
        }
        val queuedIds = remember(pendingRuns, windowedMessages) {
            queuedMessageIds(pendingRuns, windowedMessages)
        }
        val outboxEntries by produceState<List<com.you.ai.OutboxEntry>>(
            emptyList(), refreshTick, group.id,
        ) {
            value = withContext(Dispatchers.IO) {
                runCatching { com.you.ai.OutboxStore.entries(context) }
                    .getOrDefault(emptyList())
                    .filter { it.groupId == group.id }
            }
        }
        // Cache per pengirim: label tampil, warna, akun PP
        // tidak dihitung ulang tiap bubble tiap recompose.
        val senderColorByKey = remember(agents) {
            buildMap<String, Color> {
                agents.forEach { agent ->
                    val color = hexColor(agent.colorHex)
                    val labelKey = canonicalMemberKey(agent.accountLabel)
                    if (labelKey !in this) put(labelKey, color)
                    val nameKey = canonicalMemberKey(agent.name)
                    if (nameKey !in this) put(nameKey, color)
                }
            }
        }
        val displayLabelCache = remember(accounts, agents, memberAliases) {
            mutableMapOf<String, String>()
        }
        fun cachedDisplayLabel(raw: String): String =
            displayLabelCache.getOrPut(raw) { displayMemberLabel(raw) }
        val senderAccountCache = remember(accounts, agents, memberAliases) {
            mutableMapOf<String, MuseAccount?>()
        }
        val listScope = rememberCoroutineScope()
        Box(modifier = Modifier.weight(1f)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // v0.3.95 (Bos): bottom padding sebesar composer
            // melayang (48dp + padding 16x2 + napas) supaya
            // pesan terakhir tidak ketutup, tapi chat tetap
            // scroll kelihatan di belakang area composer
            // yang transparan.
            // v0.4.20 (Bos): pin rapi di bawah header Tugas/MVP —
            // chat mulai di bawah pin, tidak ketimpa/nggantung.
            contentPadding = PaddingValues(
                start = 18.dp, end = 18.dp,
                top = (if (drawerBawah) {
                    if (roadmapTasks.any { it.status != "selesai" }) 52.dp else 16.dp
                } else 132.dp) + if (pinnedMsg != null) 64.dp else 0.dp,
                bottom = 104.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            if (hiddenOlderCount > 0) {
                item(key = "muat-pesan-lama") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Muat pesan lama (" + hiddenOlderCount + ")",
                            fontFamily = NeueEinstellung,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.gold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
                                .clickable {
                                    val anchorIndex = listState.firstVisibleItemIndex
                                    val anchorOffset = listState.firstVisibleItemScrollOffset
                                    val added = minOf(150, hiddenOlderCount)
                                    renderWindow += 150
                                    listScope.launch {
                                        delay(80)
                                        // Jaga posisi baca: item yang
                                        // tadi terlihat tetap di tempat
                                        // sesudah pesan lama masuk di atas.
                                        listState.scrollToItem(
                                            anchorIndex + added -
                                                if (added >= hiddenOlderCount) 1 else 0,
                                            anchorOffset,
                                        )
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            itemsIndexed(windowedMessages, key = { _, it -> it.id }) { idx, msg ->
                            val prevMsg = shownMessages.getOrNull(hiddenOlderCount + idx - 1)
                val dayLabel = remember(msg.epochMs) {
                    java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale("id", "ID"))
                        .format(java.util.Date(msg.epochMs))
                }
                val prevDayLabel = remember(prevMsg?.epochMs) {
                    prevMsg?.let {
                        java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale("id", "ID"))
                            .format(java.util.Date(it.epochMs))
                    }
                }
                if (prevMsg == null || prevDayLabel != dayLabel) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(text = dayLabel, fontFamily = NeueEinstellung, fontSize = 11.sp, color = p.inkSoft, modifier = Modifier.clip(RoundedCornerShape(999.dp)).nfdGlass(RoundedCornerShape(999.dp), p.glassSoft).padding(horizontal = 10.dp, vertical = 3.dp))
                    }
                }
                if (lastReadAtOpen > 0 && msg.epochMs > lastReadAtOpen && (prevMsg == null || prevMsg.epochMs <= lastReadAtOpen)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(p.btn.copy(alpha = 0.6f)))
                        Text(text = "Pesan baru", fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = p.btn)
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(p.btn.copy(alpha = 0.6f)))
                    }
                }
                val me = msg.senderId == "user"
                val sys = msg.senderId == "system"
                val senderColor = senderColorByKey[canonicalMemberKey(msg.senderLabel)]
                // v0.2.4 (Bos): geser bubble = auto kutip ala
                // WhatsApp; lepas melewati ambang masuk mode balas.
                // v0.3.5 (Bos): geser ke kanan saja, ke kiri mati.
                var swipeX by remember(msg.id) { mutableFloatStateOf(0f) }
                var swipeBuzzed by remember(msg.id) { mutableStateOf(false) }
                val swipeMod = Modifier
                    .graphicsLayer { translationX = swipeX }
                    .pointerInput(msg.id, selectionMode) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                swipeBuzzed = false
                                if (swipeX > 56.dp.toPx() &&
                                    msg.senderId != "system" && !selectionMode
                                ) {
                                    replyTarget = msg
                                    // v0.3.6 (Bos): kutip tanpa
                                    // mention otomatis.
                                }
                                swipeX = 0f
                            },
                            onDragCancel = { swipeX = 0f; swipeBuzzed = false },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                swipeX = (swipeX + dragAmount)
                                    .coerceIn(0f, 88.dp.toPx())
                                if (swipeX > 56.dp.toPx() && !swipeBuzzed) {
                                    swipeBuzzed = true
                                    buzzLongPress(buzzCtx)
                                } else if (swipeX <= 56.dp.toPx()) {
                                    swipeBuzzed = false
                                }
                            },
                        )
                    }
                if (sys || me) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (swipeX != 0f && !sys) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dz_reply),
                                contentDescription = "Kutip",
                                tint = p.gold2.copy(
                                    alpha = (kotlin.math.abs(swipeX) / 56f).coerceIn(0f, 1f),
                                ),
                                modifier = Modifier
                                    .align(
                                        if (swipeX > 0) Alignment.CenterStart
                                        else Alignment.CenterEnd,
                                    )
                                    .size(22.dp),
                            )
                        }
                        MessageBubble(
                            from = if (sys) null else cachedDisplayLabel(msg.senderLabel),
                            displayName = { cachedDisplayLabel(it) },
                            text = msg.text,
                            me = me,
                            sys = sys,
                            fromColor = senderColor,
                            highlighted = msg.id == highlightId || msg.id in selectedIds,
                            replyToLabel = msg.replyToLabel,
                            replyToText = msg.replyToText,
                            reaction = reactions[msg.id],
                            attachments = msg.effectiveAttachments(),
                            textSelectable = textSelectMsgId == msg.id,
                            queued = msg.id in queuedIds,
                            failed = me && outboxEntries.any { e ->
                                (e.text.isNotBlank() && e.text == msg.text) ||
                                    e.attachments.any { a -> msg.effectiveAttachments().any { it.name == a.name } }
                            },
                            onQuoteClick = {
                                // v0.1.8: kutipan diklik HARUS lompat ke
                                // pesan asal; kalau tidak ketemu, beri
                                // tahu (jangan diam saja).
                                val pq = BridgeQuote.parse(msg.text)
                                val targetId = findQuotedMessageId(messages, pq?.label ?: msg.replyToLabel, pq?.quotedText ?: msg.replyToText, excludeId = msg.id)
                                if (targetId != null) { chatSearchOpen = false; chatQuery = ""; jumpTarget = targetId }
                                else Toast.makeText(context, "Pesan asal tidak ditemukan", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .align(if (me) Alignment.CenterEnd else Alignment.CenterStart)
                                .then(if (sys || textSelectMsgId == msg.id) Modifier else swipeMod)
                                .then(if (textSelectMsgId == msg.id) Modifier else Modifier.combinedClickable(
                                    onClick = { if (selectionMode && msg.senderId != "system") toggleSelect(msg) },
                                    onLongClick = {
                                        if (msg.senderId == "system") return@combinedClickable
                                        buzzLongPress(buzzCtx)
                                        if (selectionMode) toggleSelect(msg) else msgMenu = msg
                                    },
                                ))
                        )
                    }
                } else {
                    // PP pengirim (ketuk = ganti foto anggota itu).
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        AccountAvatar(
                            account = senderAccountCache.getOrPut(msg.senderLabel) {
                                accountForMemberLabel(accounts, msg.senderLabel, agents, memberAliases)
                            },
                            label = cachedDisplayLabel(msg.senderLabel),
                            size = 32.dp,
                            ringColor = senderColor ?: p.gold2,
                            onClick = { profileLabel = msg.senderLabel },
                            showRing = false,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f, fill = false)) {
                        if (swipeX != 0f) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dz_reply),
                                contentDescription = "Kutip",
                                tint = p.gold2.copy(
                                    alpha = (kotlin.math.abs(swipeX) / 56f).coerceIn(0f, 1f),
                                ),
                                modifier = Modifier
                                    .align(
                                        if (swipeX > 0) Alignment.CenterStart
                                        else Alignment.CenterEnd,
                                    )
                                    .size(22.dp),
                            )
                        }
                        MessageBubble(
                            from = cachedDisplayLabel(msg.senderLabel),
                            displayName = { cachedDisplayLabel(it) },
                            text = msg.text,
                            me = false,
                            sys = false,
                            fromColor = senderColor,
                            highlighted = msg.id == highlightId || msg.id in selectedIds,
                            replyToLabel = msg.replyToLabel,
                            replyToText = msg.replyToText,
                            reaction = reactions[msg.id],
                            attachments = msg.effectiveAttachments(),
                            textSelectable = textSelectMsgId == msg.id,
                            // v0.3.22 (Bos): border berdenyut
                            // kuning selama tugas anggota ini
                            // berjalan; status lain tanpa border
                            // khusus supaya tidak mengganggu.
                            taskPulseColor = if (msg.senderLabel in runningTaskLabels) {
                                Color(0xFFA78BFA)
                            } else {
                                null
                            },
                            // v0.4.31 (Bos): border chat MVP emas.
                            mvpTitle = isMvpTitle(msg.senderLabel),
                            onQuoteClick = {
                                // v0.1.8: kutipan diklik HARUS lompat ke
                                // pesan asal; kalau tidak ketemu, beri
                                // tahu (jangan diam saja).
                                val pq = BridgeQuote.parse(msg.text)
                                val targetId = findQuotedMessageId(messages, pq?.label ?: msg.replyToLabel, pq?.quotedText ?: msg.replyToText, excludeId = msg.id)
                                if (targetId != null) { chatSearchOpen = false; chatQuery = ""; jumpTarget = targetId }
                                else Toast.makeText(context, "Pesan asal tidak ditemukan", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .then(if (textSelectMsgId == msg.id) Modifier else swipeMod)
                                .then(if (textSelectMsgId == msg.id) Modifier else Modifier.combinedClickable(
                                    onClick = { if (selectionMode) toggleSelect(msg) },
                                    onLongClick = {
                                        buzzLongPress(buzzCtx)
                                        if (selectionMode) toggleSelect(msg) else msgMenu = msg
                                    },
                                )),
                        )
                        }
                    }
                }
            }
        }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupComposerSection() {
        // v0.3.5: bar mode Pilih teks — petunjuk + Selesai.
        if (textSelectMsgId != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .nfdGlass(RoundedCornerShape(16.dp), p.glassSoft)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Geser penanda untuk memilih sebagian teks, lalu Salin",
                    fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Selesai",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = p.gold,
                    modifier = Modifier.clickable { textSelectMsgId = null }.padding(6.dp),
                )
            }
        }
        // Bar balasan (ala Muse Multi): "Membalas Nama" + kutipan.
        if (replyTarget != null) {
            val target = replyTarget!!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .then(
                        if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                            blurRadius = lab.blurDpEfektif.dp
                            // v0.1.12: opasitas bar balasan ikut "Opasitas kaca".
                            backgroundColor = lab.scaledGlassAlpha(p.glassSoft)
                            noiseFactor = 0.03f
                            inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                        } else Modifier.background(lab.scaledGlassAlpha(p.glassSoft))
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Membalas ${displayMemberLabel(target.senderLabel)}",
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp, color = MemberNameLavender,
                    )
                    Text(
                        text = BridgeQuote.displayText(target.text).ifBlank { "Lampiran" },
                        fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "✕",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp, color = p.inkSoft,
                    modifier = Modifier.clickable { replyTarget = null }.padding(6.dp),
                )
            }
        }
        // Bar mode pilih (ala Muse Multi): "N dipilih" + Salin + Batal.
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    // v0.1.12: bar mode pilih ikut Glass Lab.
                    .nfdGlass(RoundedCornerShape(16.dp), p.glassStrong)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${selectedIds.size} dipilih",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, color = p.ink,
                    modifier = Modifier.weight(1f),
                )
                NfdButton(text = "Salin", onClick = {
                    copyMessages(messages.filter { it.id in selectedIds })
                    selectedIds = emptySet()
                })
                NfdButton(text = "Batal", onClick = { selectedIds = emptySet() })
            }
        }
        // v0.1.8: pemilih mention — saat mengetik "@", muncul baris
        // chip @all + @setiap anggota di atas composer (ala screenshot
        // Bos); ketuk chip untuk menyisipkan mention ke pesan.
        // Label anggota = akun grup + pengirim yang pernah berkirim
        // di grup ini (mencakup anggota Bridge tanpa akun lokal).
        val mentionAt = input.lastIndexOf('@')
        val mentionQuery = if (mentionAt >= 0) input.substring(mentionAt + 1) else ""
        val showMentions = mentionAt >= 0 && mentionQuery.none { it == ' ' || it == '\n' }
        if (showMentions) {
            // v0.2.6 (Bos: "@all buat tag semua anggota"): chip
            // @all selalu pertama — menandai semua anggota;
            // terkirim sebagai tag @all (mode SKY/Bridge anggota
            // merespons, mode relay semua anggota bergiliran).
            // v0.3.5 (Bos: "@Anggota itu ikut muncul"): label
            // "Anggota" bukan nama — jangan tampil di saran
            // mention; yang ada @all + nama anggota saja.
            // v0.1.30 (Bos: ketik @s, @sby/soekarno/soeharto
            // ngga muncul): jangan saring pakai kunci kanonis —
            // kunci itu memetakan nama presiden ke nama akun
            // lama (sby->blackxda, soekarno->experimid) jadi
            // huruf yang diketik tidak cocok nama tampilnya.
            // Saring pakai nama tampil presiden + semua varian
            // nama lama orang yang sama; urut paling relevan
            // (awalan nama tampil dulu, lalu mengandung).
            // Anggota relay tanpa akun lokal ikut dari pengirim
            // yang pernah berkirim di grup ini.
            val mentionQueryNorm = mentionQuery.lowercase().filter { it.isLetterOrDigit() }
            val mentionCandidates = (listOf("all") +
                (memberLabels + messages.map { it.senderLabel }
                    .filter {
                        !it.equals("Kamu", ignoreCase = true) &&
                            !it.equals("Bos", ignoreCase = true)
                    })
                    .map { displayMemberLabel(it) })
                .filter {
                    it.isNotBlank() &&
                        !it.equals("Anggota", ignoreCase = true) &&
                        !it.equals("Kamu", ignoreCase = true) &&
                        !it.equals("Bos", ignoreCase = true)
                }
                .distinctBy { it.lowercase().filter { c -> c.isLetterOrDigit() } }
            fun mentionRank(label: String): Int {
                if (mentionQueryNorm.isBlank()) return 0
                val displayNorm = label.lowercase().filter { it.isLetterOrDigit() }
                val variants = com.you.ai.MemberIdentity.variantKeys(label)
                return when {
                    displayNorm == mentionQueryNorm -> 0
                    displayNorm.startsWith(mentionQueryNorm) -> 1
                    variants.any { it.startsWith(mentionQueryNorm) } -> 2
                    displayNorm.contains(mentionQueryNorm) -> 3
                    variants.any { it.contains(mentionQueryNorm) } -> 4
                    else -> -1
                }
            }
            val mentionOptions = mentionCandidates
                .map { it to mentionRank(it) }
                .filter { it.second >= 0 }
                .sortedWith(
                    if (mentionQueryNorm.isBlank()) compareBy { 0 }
                    else compareBy<Pair<String, Int>> { it.second }
                        .thenBy { it.first.lowercase() }
                )
                .map { it.first }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                mentionOptions.forEach { label ->
                    NfdChip(
                        text = "@$label",
                        on = false,
                        onClick = {
                            input = input.take(mentionAt) + "@$label "
                        },
                    )
                }
            }
        }
        // v0.1.8: lampiran yang sudah dipilih (tombol "+") — chip
        // nama file + ✕ untuk batalkan, di atas composer.
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pendingAttachments.forEach { att ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (hazeState != null) Modifier.hazeChild(state = hazeState) {
                                    blurRadius = lab.blurDpEfektif.dp
                                    // v0.1.12: opasitas chip lampiran ikut "Opasitas kaca".
                                    backgroundColor = lab.scaledGlassAlpha(p.glassSoft)
                                    noiseFactor = 0.03f
                                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                                } else Modifier.background(lab.scaledGlassAlpha(p.glassSoft), RoundedCornerShape(999.dp))
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = att.name,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.ink, maxLines = 1,
                            modifier = Modifier.widthIn(max = 140.dp),
                        )
                        Text(
                            text = "✕",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, color = p.inkSoft,
                            modifier = Modifier.clickable { onRemoveAttachment(att) }.padding(2.dp),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // v0.1.8: tombol "+" di kiri composer — ketuk untuk menu
            // lampiran (Kamera, Foto, Video, Audio, File, Polling).
            // v0.3.92 (Bos): panel ketik transparan, input
            // pil BG, + bulat kiri BG, kirim bulat kanan BG
            // biar kelihatan pas scroll.
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(p.glassStrong, CircleShape)
                    .clickable { attachMenuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_plus),
                    contentDescription = "Lampiran",
                    tint = p.gold,
                    modifier = Modifier.size(26.dp),
                )
            }
            NfdField(
                value = input,
                onValueChange = { input = it },
                placeholder = "Tulis pesan ke ${group.name}…",
                singleLine = false,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 120.dp),
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(p.glassStrong, CircleShape)
                    .clickable {
                        if (input.isNotBlank() || pendingAttachments.isNotEmpty()) {
                            onSend(input, replyTarget)
                            input = ""
                            replyTarget = null
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_send),
                    contentDescription = "Kirim",
                    tint = p.ink,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
    // v0.4.17: pembungkus isi chat (Box geser keyboard).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupBodySection() {
        // Isi chat (daftar pesan + composer) digeser visual mengikuti
        // keyboard; header + bar Tanya Jawab tetap diam. clipToBounds
        // memotong daftar yang terangkat supaya tidak menimpa header.
        Box(
            modifier = Modifier
                .weight(1f)
                .clipToBounds()
                .graphicsLayer { translationY = -imeBottomPx.toFloat() },
        ) {
            // v0.3.95 (Bos): BG bawah composer transparan
            // beneran — daftar chat full sampai bawah dan
            // scroll kelihatan di belakang composer, composer
            // melayang di atasnya tanpa latar solid. Yang
            // tetap ber-BG cuma pil input, tombol + bulat
            // kiri, dan tombol kirim bulat kanan.
            Column(modifier = Modifier.fillMaxSize()) {
                GroupMessagesListSection()
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                GroupComposerSection()
            }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.GroupRoadmapSection() {
        // v0.3.60 (Bos/V200): panel roadmap di header chat,
        // ketuk titik indikator buka/tutup — panel inline di
        // bawah header, BUKAN overlay/dialog terpisah.
        // v0.3.56 (Bos): panel roadmap tugas menggantikan
        // "Tugas lagi dikerjakan" — tugas bentuk pil
        // kelap-kelip ikut progres, PP PJ + lampu
        // kelap-kelip di atasnya. Megawati isi jadwal/peta
        // jalan "[roadmap] 1 | tugas | PJ | jadwal", anggota
        // lapor "[progres] nama | 1 | status" di room, panel
        // + lampu PP update otomatis. Tekan lama pil = opsi
        // Ingatkan / Selesai / Hapus.
        // v0.3.61 (Bos): ngga ada tugas belum selesai =
        // panel ikut hilang, sama seperti indikator header.
        if (showTaskDialog &&
            roadmapTasks.any { it.status != "selesai" }
        ) {
                // v0.3.61 (Bos): border panel tugas dibuang
                // biar lebih rapih — permukaan panel tetap.
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    showBorder = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "Kerja",
                                fontFamily = NeueEinstellung,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = p.ink,
                            )
                            // v0.4.30 (Bos): tombol Tutup panel
                            // Tugas dibuang — nutup cukup ketuk
                            // pil Tugas lagi.
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(
                            modifier = Modifier
                                .heightIn(max = 460.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            // v0.3.66 (Bos): Mission Control satu
                            // layar di panel Tugas grup — ringkasan
                            // progres, anggota PP+lampu, jadwal,
                            // lalu daftar tugas di bawahnya.
                            // Megawati isi jadwal/peta jalan
                            // [roadmap], anggota lapor [progres],
                            // semua update otomatis dari room.
                            run {
                                val total = roadmapTasks.size
                                val done = roadmapTasks.count { it.status == "selesai" }
                                val running = roadmapTasks.count { it.status == "berjalan" }
                                val blocked = roadmapTasks.count {
                                    it.status == "stuk" || it.status == "gagal"
                                }
                                val empty = roadmapTasks.count { it.status == "kosong" }
                                val pct = if (total == 0) 0 else done * 100 / total
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "$done/$total selesai · $running berjalan" +
                                            (if (empty > 0) " · $empty kosong" else "") +
                                            if (blocked > 0) " · $blocked stuk/gagal" else "",
                                        fontFamily = NeueEinstellung,
                                        fontSize = 12.sp,
                                        color = p.inkSoft,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "$pct%",
                                        fontFamily = NeueEinstellung,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = p.btn,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(lab.scaledGlassAlpha(p.glassSoft)),
                                ) {
                                    if (pct > 0) Box(
                                        modifier = Modifier
                                            .fillMaxWidth(pct / 100f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0xFF22C55E)),
                                    )
                                }
                                // v0.4.12 (Bos): MVP pindah ke
                                // header, panel Kerja cuma Tugas.
                                // v0.3.68 (Bos): Jadwal sama Tugas jangan
                                // dobel — jadwal tampil di pil tugas.
                            }
                            // v0.4.12 (Bos): panel Kerja satu
                            // kolom daftar Tugas saja; MVP di
                            // header (pil emas sebelah Tugas).
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                            Text(
                                "Tugas",
                                fontFamily = NeueEinstellung,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = p.ink,
                            )
                            if (roadmapTasks.isEmpty()) {
                                Text(
                                    "Belum ada roadmap.",
                                    color = p.inkSoft,
                                )
                            }
                            val boardOrder = listOf("Antre", "Jalan", "Selesai")
                            val boardTasks = roadmapTasks.sortedWith(
                                compareBy({ boardOrder.indexOf(it.board) }, { it.no })
                            )
                            var lastBoard = ""
                            boardTasks.forEach { task ->
                                if (task.board != lastBoard) {
                                    lastBoard = task.board
                                    Text(
                                        task.board + " · " +
                                            boardTasks.count { it.board == task.board },
                                        fontFamily = NeueEinstellung,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = p.inkSoft,
                                    )
                                }
                                val taskKey = task.msgId + "#" + task.no + "#" + task.title
                                val taskColor = taskStatusColor(task.status)
                                val blinking = task.status == "berjalan"
                                Box {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(lab.scaledGlassAlpha(p.glassSoft))
                                            // v0.3.61 (Bos): border
                                            // pil di panel tugas
                                            // dibuang biar rapih;
                                            // status tetap dari
                                            // lampu PP + teks kanan.
                                            .graphicsLayer {
                                                alpha = if (blinking) {
                                                    0.55f + 0.45f * lampPulse.value
                                                } else 1f
                                            }
                                            .combinedClickable(
                                                onClick = {
                                                    expandedTaskKey =
                                                        if (expandedTaskKey == taskKey) null else taskKey
                                                },
                                                onLongClick = {
                                                    buzzLongPress(buzzCtx)
                                                    taskMenuKey = taskKey
                                                },
                                            )
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        // PP PJ + lampu di atasnya.
                                        Box {
                                            AccountAvatar(
                                                account = accountForMemberLabel(
                                                    accounts, task.owner, agents, memberAliases,
                                                ),
                                                label = task.owner,
                                                size = 20.dp,
                                                ringColor = p.edgeSoft,
                                                showRing = false,
                                            )
                                            // v0.3.62 (Bos): indikator
                                            // abu "belum" dihapus.
                                            if (task.status != "belum") Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = 2.dp, y = (-2).dp)
                                                    .size(10.dp)
                                                    .graphicsLayer {
                                                        alpha = if (blinking) lampPulse.value else 1f
                                                    }
                                                    .clip(CircleShape)
                                                    .background(taskColor)
                                                                )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            // v0.3.60 (V200): judul
                                            // pendek 1 baris, rincian
                                            // kecil di bawahnya.
                                            Text(
                                                text = task.title,
                                                fontFamily = NeueEinstellung,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = p.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val detail = listOf(
                                                task.code,
                                                task.owner,
                                                task.schedule,
                                            ).filter { it.isNotBlank() }
                                                .joinToString(" · ")
                                            if (detail.isNotBlank()) {
                                                Text(
                                                    text = detail,
                                                    fontFamily = NeueEinstellung,
                                                    fontSize = 11.sp,
                                                    color = p.inkSoft,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            // v0.3.62 (Bos): rincian
                                            // sebaris saja, tidak muat =
                                            // "Lihat selengkapnya".
                                            if (expandedTaskKey != taskKey &&
                                                (task.title.length > 42 ||
                                                    detail.length > 48)
                                            ) {
                                                Text(
                                                    text = "Lihat selengkapnya",
                                                    fontFamily = NeueEinstellung,
                                                    fontSize = 11.sp,
                                                    color = p.btn,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .clickable {
                                                            expandedTaskKey = taskKey
                                                        }
                                                        .padding(vertical = 2.dp),
                                                )
                                            }
                                            // Ketuk pil = lengkap.
                                            if (expandedTaskKey == taskKey) {
                                                Text(
                                                    text = listOf(
                                                        task.title,
                                                        task.owner,
                                                        task.schedule,
                                                        task.status,
                                                    ).filter { it.isNotBlank() }
                                                        .joinToString(" · "),
                                                    fontFamily = NeueEinstellung,
                                                    fontSize = 11.5.sp,
                                                    color = p.ink,
                                                )
                                            }
                                        }
                                        // Status di kanan pil.
                                        Text(
                                            text = task.status,
                                            fontFamily = NeueEinstellung,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp,
                                            color = taskColor,
                                            maxLines = 1,
                                        )
                                    }
                                    androidx.compose.material3.DropdownMenu(
                                        expanded = taskMenuKey == taskKey,
                                        onDismissRequest = { taskMenuKey = null },
                                        containerColor = p.solidSurface,
                                        modifier = Modifier.border(
                                            1.dp, p.edgeSoft, RoundedCornerShape(16.dp),
                                        ),
                                    ) {
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text("Ingatkan", color = p.ink) },
                                            onClick = {
                                                taskMenuKey = null
                                                showTaskDialog = false
                                                onSend(
                                                    "@${task.owner} tugas ${task.no} udah nyampe mana prosesnya",
                                                    null,
                                                )
                                            },
                                        )
                                        listOf("Selesai", "Hapus").forEach { label ->
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(label, color = p.ink) },
                                                onClick = {
                                                    val updated = hiddenTaskIds + task.msgId
                                                    hiddenTaskIds = updated
                                                    context.getSharedPreferences(
                                                        "elixir_hidden_tasks",
                                                        android.content.Context.MODE_PRIVATE,
                                                    ).edit().putStringSet("ids", updated).apply()
                                                    taskMenuKey = null
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            // v0.3.59 (Bos): legenda ikut ramping,
                            // membungkus ke baris berikut.
                            androidx.compose.foundation.layout.FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(
                                    "berjalan", "selesai", "kosong",
                                    "stuk", "gagal",
                                ).forEach { label ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier.size(8.dp).clip(CircleShape)
                                                .background(taskStatusColor(label))
                                                .border(0.5.dp, p.inkSoft, CircleShape),
                                        )
                                        Text(
                                            text = label,
                                            color = taskStatusColor(label),
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }
    @Composable
    fun GroupTaskProfileSection() {
        // Elixir v0.2.0: kartu profil anggota (spek drawer) —
        // avatar 72, nama, peran, kuota Weekly/Additional,
        // tombol Mention + Buka akun. Scrim ketuk = tutup.
        profileLabel?.let { label ->
            val account = accountForMemberLabel(accounts, label, agents, memberAliases)
            // v0.4.36: nama tampil label akun menang, kartu sama
            // persis dari chip anggota maupun akun.
            val displayLabel = account?.label ?: label
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable { profileLabel = null },
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .clickable { },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AccountAvatar(
                            account = account,
                            label = displayLabel,
                            size = 52.dp,
                            ringColor = p.btn,
                            showRing = false,
                            // v0.4.37: ketuk PP di kartu profil =
                            // ganti foto, langsung berubah di
                            // kartu akun (satu kunci kanonis).
                            onClick = {
                                if (account != null) onChangeAccountPhoto(account)
                                else onChangeSenderPhoto(displayLabel)
                            },
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = displayLabel,
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                            fontSize = 18.4.sp, color = p.ink, maxLines = 1,
                        )
                        Text(
                            text = account?.let { "Akun Muse" } ?: "Anggota grup",
                            fontFamily = NeueEinstellung, fontSize = 12.8.sp, color = p.inkSoft,
                        )
                        // v0.3.5: ubah gelar anggota — kolom +
                        // Simpan, tampil di chip anggota.
                        var titleDraft by remember(label) {
                            mutableStateOf(roleByLabel[canonicalMemberKey(label)] ?: "")
                        }
                        var nameDraft by remember(label) {
                            mutableStateOf(displayLabel)
                        }
                        if (account != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Nama",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp, color = p.inkSoft,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            NfdField(
                                value = nameDraft,
                                onValueChange = { if (it.length <= 24) nameDraft = it },
                                placeholder = "Nama akun",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Gelar",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp, color = p.inkSoft,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        NfdField(
                            value = titleDraft,
                            onValueChange = { titleDraft = it },
                            placeholder = "mis. Koordinator",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(999.dp))
                                .nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                                .clickable {
                                    val gelar = titleDraft.trim()
                                    // v0.4.37: gelar kunci kanonis,
                                    // varian lama dibuang; nama
                                    // diganti di grup langsung
                                    // berubah di kartu akun.
                                    val editor = titlePrefs.edit()
                                    titlePrefs.all.keys.filter {
                                        canonicalMemberKey(it) == canonicalMemberKey(displayLabel)
                                    }.forEach { editor.remove(it) }
                                    if (gelar.isBlank()) editor.remove(canonicalMemberKey(displayLabel))
                                    else editor.putString(canonicalMemberKey(displayLabel), gelar)
                                    editor.apply()
                                    titles = titles.filterKeys {
                                        canonicalMemberKey(it) != canonicalMemberKey(displayLabel)
                                    } + (canonicalMemberKey(displayLabel) to gelar)
                                    if (account != null) {
                                        onSetMemberTitle(account, gelar)
                                        val newName = nameDraft.trim()
                                        if (newName.isNotBlank() && newName != displayLabel) {
                                            onRenameMember(account, newName)
                                        }
                                    }
                                    Toast.makeText(context, "Disimpan", Toast.LENGTH_SHORT).show()
                                    profileLabel = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Simpan",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                fontSize = 13.sp, color = p.ink,
                            )
                        }
                        account?.usageQuota?.let { q ->
                            Spacer(modifier = Modifier.height(14.dp))
                            ProfileQuotaRow("Weekly", q.weeklyUsedPercent)
                            Spacer(modifier = Modifier.height(8.dp))
                            ProfileQuotaRow("Additional", q.additionalUsedPercent)
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .nfdGlass(RoundedCornerShape(999.dp), p.glassSoft)
                                    .clickable {
                                        input = if (input.isBlank()) "@$displayLabel " else "$input@$displayLabel "
                                        profileLabel = null
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Mention",
                                    fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp, color = p.ink,
                                )
                            }
                            if (account != null) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .nfdGlass(RoundedCornerShape(999.dp), p.glassStrong).border(1.dp, p.edge, RoundedCornerShape(999.dp))
                                        .clickable {
                                            profileLabel = null
                                            onOpenAccount(account)
                                        }
                                        .padding(vertical = 11.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Buka akun",
                                        fontFamily = NeueEinstellung, fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp, color = p.ink,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun GroupMsgMenuSection() {
        // v0.2.4: menu tekan lama ala Telegram (video Bos) —
        // baris reaksi emoji di atas, menu ringkas berikon di
        // bawahnya, kaca blur inline. Pesan orang lain: Balas,
        // Salin, Pilih, Bagikan. Pesan sendiri: Edit, Hapus, Pin.
        msgMenu?.let { msg ->
            val mine = msg.senderId == "user"
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .expandedScrim()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable(onClick = { msgMenu = null }),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clickable(onClick = {}),
                ) {
                    // Baris reaksi emoji.
                    GlassCard(shape = RoundedCornerShape(999.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥", "🎉", "👏").forEach { emoji ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .then(
                                            if (reactions[msg.id] == emoji)
                                                Modifier
                                            else Modifier
                                        )
                                        .clickable {
                                            setReaction(msg.id, emoji)
                                            msgMenu = null
                                        }
                                        .padding(horizontal = 5.dp, vertical = 4.dp),
                                ) {
                                    Text(text = emoji, fontSize = 18.sp)
                                }
                            }
                        }
                    }
                    // Menu ringkas berikon.
                    GlassCard(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.width(260.dp),
                    ) {
                        androidx.compose.foundation.layout.FlowRow(modifier = Modifier.padding(vertical = 6.dp), maxItemsInEachRow = 2) {
                            @Composable
                            fun item(
                                icon: androidx.compose.ui.graphics.painter.Painter,
                                label: String,
                                danger: Boolean = false,
                                action: () -> Unit,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .width(130.dp)
                                        .clickable { action() }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Icon(
                                        painter = icon,
                                        contentDescription = label,
                                        tint = if (danger) Color(0xFFF87171) else p.inkSoft,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = label,
                                        fontFamily = NeueEinstellung,
                                        fontSize = 13.5.sp,
                                        color = if (danger) Color(0xFFF87171) else p.ink,
                                    )
                                }
                            }
                            if (mine) {
                                item(painterResource(R.drawable.ic_dz_pen), "Edit") {
                                    editText = msg.text
                                    editMsg = msg
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_trash), "Hapus", danger = true) {
                                    onDeleteMessage(msg)
                                    msgMenu = null
                                    Toast.makeText(context, "Pesan dihapus", Toast.LENGTH_SHORT).show()
                                }
                                item(painterResource(R.drawable.ic_dz_clone), "Pilih teks") {
                                    textSelectMsgId = msg.id
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_thumbtack), "Pin") {
                                    onSendMarkerText(TeamStore.pinMessage(
                                        context, group.id, group.name, msg.id, msg.senderLabel,
                                        BridgeQuote.displayText(msg.text),
                                        msg.effectiveAttachments().firstOrNull()?.name ?: "",
                                        msg.effectiveAttachments().firstOrNull()?.mime ?: "",
                                        msg.effectiveAttachments().firstOrNull()?.uri ?: ""))
                                    onSendMarkerText(
                                        "📌 Pesan dipin oleh Bos: ${displayMemberLabel(msg.senderLabel)}: " + (BridgeQuote.displayText(msg.text).take(200).ifBlank { msg.effectiveAttachments().firstOrNull()?.let { (if ((it.mime ?: "").startsWith("video/")) "🎬 " else "📎 ") + (it.name ?: "Lampiran") } ?: "" }))
                                    pinTick++
                                    Toast.makeText(context, "Pesan dipin", Toast.LENGTH_SHORT).show()
                                    msgMenu = null
                                }
                            } else {
                                item(painterResource(R.drawable.ic_dz_reply), "Balas") {
                                    // v0.3.6 (Bos): Balas = kutip
                                    // saja, tanpa @mention otomatis.
                                    replyTarget = msg
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_clone), "Salin") {
                                    copyMessages(listOf(msg))
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_clone), "Pilih teks") {
                                    textSelectMsgId = msg.id
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_circle_check), "Pilih") {
                                    selectedIds = setOf(msg.id)
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_thumbtack), "Pin") {
                                    onSendMarkerText(TeamStore.pinMessage(
                                        context, group.id, group.name, msg.id, msg.senderLabel,
                                        BridgeQuote.displayText(msg.text),
                                        msg.effectiveAttachments().firstOrNull()?.name ?: "",
                                        msg.effectiveAttachments().firstOrNull()?.mime ?: "",
                                        msg.effectiveAttachments().firstOrNull()?.uri ?: ""))
                                    onSendMarkerText(
                                        "📌 Pesan dipin oleh Bos: ${displayMemberLabel(msg.senderLabel)}: " + (BridgeQuote.displayText(msg.text).take(200).ifBlank { msg.effectiveAttachments().firstOrNull()?.let { (if ((it.mime ?: "").startsWith("video/")) "🎬 " else "📎 ") + (it.name ?: "Lampiran") } ?: "" }))
                                    pinTick++
                                    Toast.makeText(context, "Pesan dipin", Toast.LENGTH_SHORT).show()
                                    msgMenu = null
                                }
                                item(painterResource(R.drawable.ic_dz_arrow_up_from_square), "Bagikan") {
                                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            android.content.Intent.EXTRA_TEXT,
                                            BridgeQuote.displayText(msg.text),
                                        )
                                    }
                                    context.startActivity(
                                        android.content.Intent.createChooser(share, "Bagikan pesan"),
                                    )
                                    msgMenu = null
                                }
                            }
                        }
                    }
                }
            }
        }

        // v0.1.8: MENU LAMPIRAN (tombol "+" di composer) — overlay
        // INLINE kaca kecil di atas composer: Kamera, Foto, Video,
        // Audio, File, Polling. Ketuk di luar = tutup.
        if (attachMenuOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable(onClick = { attachMenuOpen = false }),
                contentAlignment = Alignment.BottomCenter,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .offset(y = (-(imeBottomPx / density.density)).dp)
                        // v0.3.1 (Bos: panel salah arah ke bawah +
                        // ketutup keyboard): panel muncul KE ATAS
                        // dari composer dan naik mengikuti keyboard
                        // (offset IME), jadi tidak pernah ketutup
                        // keyboard. Latar pekat solid Salt di bawah
                        // kaca supaya teks chat di belakang tidak
                        // tembus tumpang tindih (v0.3.7: bukan teal).
                        .padding(bottom = 84.dp)
                        .clickable(enabled = true, onClick = {}),
                ) {
                    // v0.3.1 (Bos: "Di simulasi ngga gini perasaan"):
                    // panel lampiran persis simulasi — grid 3 gap 10,
                    // item radius 18 padding 13/8/11, lingkaran ikon
                    // 42, urutan Kamera/Foto/Video/Audio/File/Polling.
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listOf(
                            Triple("Kamera", painterResource(R.drawable.ic_dz_camera), GroupAttachAction.CAMERA),
                            Triple("Foto", painterResource(R.drawable.ic_dz_image), GroupAttachAction.PHOTO),
                            Triple("Video", painterResource(R.drawable.ic_dz_video), GroupAttachAction.VIDEO),
                            Triple("Audio", painterResource(R.drawable.ic_dz_music), GroupAttachAction.AUDIO),
                            Triple("File", painterResource(R.drawable.ic_dz_file), GroupAttachAction.FILE),
                            Triple("Polling", painterResource(R.drawable.ic_dz_chart_bar), GroupAttachAction.POLL),
                        ).chunked(3).forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowItems.forEach { (label, icon, action) ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .nfdGlass(RoundedCornerShape(16.dp), p.glassSoft)
                                            .clickable {
                                                attachMenuOpen = false
                                                if (action == GroupAttachAction.POLL) {
                                                    pollQuestion = ""
                                                    pollOptions.clear()
                                                    pollOptions.add("")
                                                    pollOptions.add("")
                                                    pollDialogOpen = true
                                                } else {
                                                    onAttachAction(action)
                                                }
                                            }
                                            .padding(top = 12.dp, start = 6.dp, end = 6.dp, bottom = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(painter = icon, contentDescription = label, tint = p.gold, modifier = Modifier.size(28.dp))
                                        }
                                        Text(
                                            text = label,
                                            fontFamily = NeueEinstellung,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp, color = p.ink,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    }
    // v0.4.17: sub-composable hasil pecahan NfdGroupChat
    // (method raksasa lewat batas JIT 16952 instruksi).
    @Composable
    fun GroupPollDialogSection() {
        // v0.1.8: DIALOG BUAT POLLING — pertanyaan + 2..5 pilihan,
        // "Buat polling" menyimpan ke TeamStore dan mengirim marker
        // ke anggota lain (Bridge + realtime mode SKY).
        if (pollDialogOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .expandedScrim()
                    .background(Color.Black.copy(alpha = 0.15f))
                    .clickable(onClick = { pollDialogOpen = false }),
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clickable(enabled = true, onClick = {}),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Buat polling", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = p.ink)
                        NfdField(
                            value = pollQuestion,
                            onValueChange = { pollQuestion = it },
                            placeholder = "Pertanyaan polling…",
                        )
                        pollOptions.forEachIndexed { idx, opt ->
                            NfdField(
                                value = opt,
                                onValueChange = { pollOptions[idx] = it },
                                placeholder = "Pilihan ${idx + 1}",
                            )
                        }
                        if (pollOptions.size < 5) {
                            Text(
                                text = "+ Tambah pilihan",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp, color = p.gold,
                                modifier = Modifier.clickable { pollOptions.add("") }.padding(vertical = 4.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            NfdButton(text = "Batal", onClick = { pollDialogOpen = false })
                            Spacer(modifier = Modifier.width(8.dp))
                            NfdButton(text = "Buat polling", solid = true, onClick = {
                                val opts = pollOptions.map { it.trim() }.filter { it.isNotBlank() }
                                if (pollQuestion.isBlank() || opts.size < 2) {
                                    Toast.makeText(context, "Isi pertanyaan + minimal 2 pilihan.", Toast.LENGTH_SHORT).show()
                                    return@NfdButton
                                }
                                onCreatePoll(pollQuestion.trim(), opts)
                                pollQuestion = ""
                                pollOptions.clear()
                                pollOptions.add("")
                                pollOptions.add("")
                                pollDialogOpen = false
                                pinTick++
                            })
                        }
                    }
                }
            }
        }
        if (detailOpen) {
            GlassDialog(onDismiss = { detailOpen = false }, title = group.name, confirmButton = { NfdButton(text = "Tutup", solid = true, onClick = { detailOpen = false }) }, dismissButton = {}) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // v0.4.29 (Bos CF819): detail grup tampil PP
                    // grup yang sama dengan header/daftar grup;
                    // ketuk PP = ganti foto grup.
                    val detailPhotoRevision = com.you.ai.ProfilePhotoStore.revision
                    val detailPhoto = remember(detailPhotoRevision, group.name, group.id) {
                        com.you.ai.ProfilePhotoStore.get(context, "grup-${group.id}")
                            ?: com.you.ai.ProfilePhotoStore.get(context, group.name)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (detailPhoto != null && !group.name.equals("ELIXIR", ignoreCase = true)) {
                            AccountAvatar(account = null, label = group.name, size = 44.dp,
                                ringColor = p.edgeSoft, showRing = false,
                                uriOverride = detailPhoto,
                                onClick = { onChangeGroupPhoto(group) },
                                photoKey = if (com.you.ai.ProfilePhotoStore.get(context, "grup-${group.id}") != null)
                                    "grup-${group.id}" else null)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clickable { onChangeGroupPhoto(group) },
                                contentAlignment = Alignment.Center,
                            ) {
                                DefaultGroupLogo(size = 44.dp)
                            }
                        }
                        Text(text = "$memberCount anggota · ${when (group.transportMode) { "cloudflare" -> "Cloudflare"; else -> "Supabase" }}", fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { memberLabels.chunked(5).forEach { col -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { col.forEach { label -> Text(text = "• $label", fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.ink) } } } }
                }
            }
        }
        editMsg?.let { msg ->
            GlassDialog(
                onDismiss = { editMsg = null },
                title = "Edit pesan",
                confirmButton = {
                    NfdButton(text = "Simpan", solid = true, onClick = {
                        if (editText.isBlank()) return@NfdButton
                        onEditMessage(msg, editText)
                        editMsg = null
                    })
                },
                dismissButton = {
                    NfdButton(text = "Batal", onClick = { editMsg = null })
                },
            ) {
                    NfdField(value = editText, onValueChange = { editText = it }, placeholder = "Isi pesan", singleLine = false, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp))
                
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // v0.2.1: sumber Haze hanya lapisan latar — dulu membungkus
        // seluruh layar chat termasuk bubble/composer kaca, jadi
        // blur tidak pernah bekerja di sini (akar sama NfdHome).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeState != null) Modifier.haze(state = hazeState) else Modifier),
        ) {
            NfdBackground()
        }
        // v0.4.17 (Bos: "blurnya ilang", kartu profil solid/
        // tembus tajam): sumber Haze hanya wallpaper, isi chat
        // bukan sumber blur, jadi kaca dialog tidak pernah
        // mem-blur chat di belakangnya. Isi chat di-blur
        // langsung selama overlay/dialog terbuka (radius ikut
        // Glass Lab/Material; Warna Solid = tanpa blur),
        // permukaan dialog tetap kaca seperti semula.
        val overlayOpen = profileLabel != null ||
            msgMenu != null || attachMenuOpen || pollDialogOpen || pollToDelete != null || pollResultsFor != null ||
            detailOpen || editMsg != null
        val overlayBlurDp = if (overlayOpen) lab.materialBlur() ?: 0f else 0f
        if (drawerBawah) {
            // v0.3.94 (Bos): HANYA mode bawah — header atas
            // tetap strip solid segaris tandanya (bgEnd,
            // chat tidak ketimpa di situ), area bar Tugas
            // di bawahnya TRANSPARAN beneran melayang di
            // atas chat: chat scroll kelihatan di belakang
            // pil Tugas, pilnya saja yg dikasih BG tipis.
            // Dulu Column berurutan, bar Tugas makan baris
            // sendiri di atas latar solid, jadi kelihatan
            // header bawah belum transparan.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (overlayBlurDp > 0f) Modifier.blur(overlayBlurDp.dp) else Modifier)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    Spacer(
                        modifier = Modifier.height(
                            with(density) {
                                (WindowInsets.statusBars
                                    .getTop(density) +
                                    headerTopPx).toDp()
                            }
                        )
                    )
                    GroupBodySection()
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            // v0.3.94 (Bos): header utama bawah
                            // dikasih round biar ngga kaku —
                            // sudut bawah strip header melengkung,
                            // hanya chat mode bawah, tab lain tidak.
                            .clip(
                                RoundedCornerShape(
                                    bottomStart = 20.dp,
                                    bottomEnd = 20.dp,
                                )
                            )
                            .background(
                                p.bgEnd,
                                RoundedCornerShape(
                                    bottomStart = 20.dp,
                                    bottomEnd = 20.dp,
                                ),
                            )
                            .onSizeChanged {
                                if (it.height > 0 &&
                                    it.height != headerTopPx
                                ) headerTopPx = it.height
                            }
                    ) {
                        GroupHeaderSection(1)
                    }
                    // Bar Tugas: tanpa background sama sekali.
                    GroupHeaderSection(2)
                    GroupRoadmapSection()
                    GroupControlsSection()
                }
            }
        } else {
            // Mode samping: tidak diubah, persis v0.3.91 —
            // header transparan melayang di atas chat.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (overlayBlurDp > 0f) Modifier.blur(overlayBlurDp.dp) else Modifier)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    GroupBodySection()
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    GroupHeaderSection()
                    GroupRoadmapSection()
                    GroupControlsSection()
                }
            }
        }

        GroupTaskProfileSection()
        GroupMsgMenuSection()
        GroupPollDialogSection()
        // v0.4.21: konfirmasi hapus poling (tekan lama kartu).
        pollToDelete?.let { poll ->
            GlassDialog(
                onDismiss = { pollToDelete = null },
                title = "Hapus",
                confirmButton = {
                    NfdButton(text = "Hapus", solid = true, onClick = {
                        onDeletePoll(poll.id)
                        pollToDelete = null
                        pinTick++
                    })
                },
                dismissButton = {
                    NfdButton(text = "Batal", onClick = { pollToDelete = null })
                },
            ) {
                Text(
                    text = "\u201c${poll.question}\u201d dihapus permanen dari grup ini.",
                    fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                )
            }
        }
        // v0.4.22: "Lihat hasil" — rincian siapa vote opsi apa.
        pollResultsFor?.let { poll ->
            GlassDialog(
                onDismiss = { pollResultsFor = null },
                title = poll.question,
                confirmButton = {
                    NfdButton(text = "Tutup", solid = true, onClick = { pollResultsFor = null })
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    poll.options.forEach { opt ->
                        val fraction = (opt.votes.toFloat() / memberCount.coerceAtLeast(1)).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${opt.text} \u00b7 ${(fraction * 100).toInt()}% \u00b7 ${opt.votes} vote",
                                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp, color = p.ink,
                            )
                            Text(
                                text = if (opt.voters.isNotEmpty()) opt.voters.map { displayMemberLabel(it) }.distinct().joinToString(", ")
                                    else if (opt.votes > 0) "Pemilih tidak tercatat"
                                    else "Belum ada yang vote",
                                fontFamily = NeueEinstellung, fontSize = 12.sp, color = p.inkSoft,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================
// DIALOG
// ======================================================================

/**
 * v0.3.23 (Bos: "Ini ngga di bikin glash?"): dialog kaca
 * netral pola panel tugas/menu tekan lama v0.3.21 — panel
 * inline GlassCard + scrim ketuk-tutup, bukan AlertDialog
 * solid. Mode kaca = kaca netral tidak ikut Dynamic;
 * mode Warna Solid = balik solid (GlassCard yang mengatur).
 * Kaca ya kaca, solid ya solid.
 */
/**
 * v0.3.25 (Bos: "Lubliat kotak di panel grup?"): scrim dialog
 * inline dirender di dalam kotak konten halaman (padding 16dp),
 * jadi tepi scrim berhenti sebelum tepi layar dan terbaca
 * sebagai garis kotak mengelilingi panel halaman (Tampilan +
 * kartu grup). Scrim diperluas melewati batas wadahnya ke
 * segala arah — pusat panel tidak bergeser — supaya gelapnya
 * menyambung layar penuh tanpa tepi kotak. Berlaku semua
 * dialog inline pola ini (Grup/Chat/Akun/Agen).
 */
fun Modifier.expandedScrim(): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val extraX = 32.dp.roundToPx()
        val extraY = 240.dp.roundToPx()
        val placeable = measurable.measure(
            constraints.copy(
                minWidth = constraints.maxWidth + extraX * 2,
                maxWidth = constraints.maxWidth + extraX * 2,
                minHeight = constraints.maxHeight + extraY * 2,
                maxHeight = constraints.maxHeight + extraY * 2,
            )
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(-extraX, -extraY)
        }
    }
}

/**
 * v0.4.17: host dialog di akar NfdHome. Dialog dirender di
 * luar kotak konten supaya konten (daftar/chat) bisa di-blur
 * di belakangnya tanpa ikut mem-blur dialognya sendiri.
 * Tanpa host (mis. layar chat grup) dialog tampil inline
 * seperti semula dan isi chat yang di-blur.
 */
class GlassDialogHost {
    var entry by mutableStateOf<Pair<Any, @Composable () -> Unit>?>(null)
}

val LocalGlassDialogHost = compositionLocalOf<GlassDialogHost?> { null }

@Composable
private fun HostedDialog(ui: @Composable () -> Unit): Boolean {
    val host = LocalGlassDialogHost.current ?: return false
    val token = remember { Any() }
    SideEffect { host.entry = token to ui }
    DisposableEffect(token) {
        onDispose { if (host.entry?.first === token) host.entry = null }
    }
    return true
}

@Composable
fun GlassDialog(
    onDismiss: () -> Unit,
    title: String? = null,
    confirmButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    // v0.4.7 (Bos): panel menu tekan lama lebih kecil/sempit.
    widthFraction: Float = 0.85f,
    content: @Composable () -> Unit = {},
) {
    val p = NfdColors
    val drawerShift = LocalDrawerShiftDp.current
    val ui: @Composable () -> Unit = {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset(x = (-drawerShift).dp)
            .expandedScrim()
            .background(Color.Black.copy(alpha = 0.15f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(
            shape = RoundedCornerShape(16.dp),
            showBorder = true,
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .clickable { },
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (title != null) {
                    Text(
                        title,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp, color = p.ink,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Box(modifier = Modifier.heightIn(max = 440.dp)) {
                    content()
                }
                if (confirmButton != null || dismissButton != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dismissButton?.invoke()
                        if (dismissButton != null && confirmButton != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        confirmButton?.invoke()
                    }
                }
            }
        }
    }
    }
    if (!HostedDialog(ui)) ui()
}

@Composable
fun AddAccountDialog(
    suggestedLabel: String,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    val p = NfdColors
    var label by remember { mutableStateOf(suggestedLabel) }
    var accentId by remember { mutableStateOf(AccentPreset.GOLD.id) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Tambah akun",
        confirmButton = {
            NfdButton(text = "Buat & buka", solid = true, onClick = {
                if (label.isBlank()) return@NfdButton
                onCreate(label.trim(), accentId)
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            Column {
                NfdField(value = label, onValueChange = { if (it.length <= 24) label = it }, placeholder = "Nama akun")
                Spacer(modifier = Modifier.height(12.dp))
                Text("Warna aksen", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.inkSoft)
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(preset.color)
                                .border(
                                    width = if (preset.id == accentId) 2.dp else 1.dp,
                                    color = if (preset.id == accentId) p.ink else p.edgeSoft,
                                    shape = CircleShape,
                                )
                                .clickable { accentId = preset.id },
                        )
                    }
                }
            }
        
    }
}

@Composable
fun GroupMenuDialog(
    group: LocalGroup,
    onDismiss: () -> Unit,
    onOpen: () -> Unit = {},
    onEdit: () -> Unit,
    onEditMembers: () -> Unit = {},
    onChangePhoto: () -> Unit = {},
    onDelete: () -> Unit,
    onAdd: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val p = NfdColors
    val drawerShift = LocalDrawerShiftDp.current
    val ui: @Composable () -> Unit = {
    // v0.3.21 (Bos): menu tekan lama kartu grup jadi KACA —
    // panel inline GlassCard (pola panel tugas/Lab Kaca),
    // bukan AlertDialog solid. Item + fungsi tidak berubah.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset(x = (-drawerShift).dp)
            .expandedScrim()
            .background(Color.Black.copy(alpha = 0.15f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(
            shape = RoundedCornerShape(16.dp),
            showBorder = true,
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .clickable { },
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(group.name, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = p.ink)
                Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // Menu kartu grup (long-press / titik tiga): Sematkan,
                // Edit, Hapus, Tambah. Sematkan pindah ke sini saat
                // tombol pin di kartu diganti titik tiga (v0.1.6).
                // v0.4.7 (Bos): 3 baris kecil (2+2+2), sama panel lain.
                listOf(
                    "Buka" to onOpen,
                    "Edit" to onEdit,
                    // v0.4.10 (Bos): Edit anggota grup (tambah/hapus).
                    "Edit anggota" to onEditMembers,
                    "Ganti profil grup" to onChangePhoto,
                    "Hapus" to onDelete,
                    "Tambah" to onAdd,
                    (if (group.pinned) "Lepas sematan" else "Sematkan grup") to onTogglePin,
                ).chunked(2).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowItems.forEach { (label, action) ->
                            Text(
                                text = label,
                                fontFamily = NeueEinstellung, fontSize = 13.5.sp,
                                color = if (label == "Hapus") p.bad else p.ink,
                                maxLines = 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(onClick = action)
                                    .padding(vertical = 5.dp),
                            )
                        }
                    }
                }
            }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    NfdButton(text = "Tutup", onClick = onDismiss)
                }
            }
        }
    }
    }
    if (!HostedDialog(ui)) ui()
}

@Composable
fun RenameGroupDialog(
    group: LocalGroup,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val p = NfdColors
    var name by remember { mutableStateOf(group.name) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Edit grup",
        confirmButton = {
            NfdButton(text = "Simpan", solid = true, onClick = {
                if (name.isBlank()) return@NfdButton
                onSave(name.trim())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            NfdField(value = name, onValueChange = { if (it.length <= 32) name = it }, placeholder = "Nama grup")
        
    }
}

@Composable
fun AgentMenuDialog(
    agent: NfdAgent,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAdd: () -> Unit,
) {
    val p = NfdColors
    GlassDialog(
        onDismiss = onDismiss,
        title = agent.name,
        widthFraction = 0.62f,
        confirmButton = {
            NfdButton(text = "Tutup", onClick = onDismiss)
        },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // v0.4.7 (Bos): menu long-press kartu agen 3 baris
                // kecil: Edit, Hapus, Tambah.
                listOf("Edit agen" to onEdit, "Hapus agen" to onDelete, "Tambah agen" to onAdd).forEach { (label, action) ->
                    Text(
                        text = label,
                        fontFamily = NeueEinstellung, fontSize = 13.5.sp,
                        color = if (label == "Hapus agen") p.bad else p.ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = action)
                            .padding(vertical = 5.dp),
                    )
                }
            }
        
    }
}

@Composable
fun AccountMenuDialog(
    account: MuseAccount,
    onDismiss: () -> Unit,
    onOpen: () -> Unit = {},
    onRename: () -> Unit,
    onReset: () -> Unit,
    onDelete: () -> Unit,
    onAdd: () -> Unit = {},
    // v0.3.94 (Bos): profil per kartu akun tab Akun.
    sleeping: Boolean = false,
    onSleepWake: () -> Unit = {},
    onLogout: () -> Unit = {},
    onTimezone: () -> Unit = {},
) {
    val p = NfdColors
    GlassDialog(
        onDismiss = onDismiss,
        title = account.label,
        widthFraction = 0.62f,
        confirmButton = {
            NfdButton(text = "Tutup", onClick = onDismiss)
        },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // v0.4.7 (Bos): menu long-press akun 3 baris kecil
                // (2+2+1): Buka/Edit, Hapus/Tambah, Reset sesi.
                listOf("Buka" to onOpen, "Edit" to onRename, if (sleeping) "Bangunkan" to onSleepWake else "Tidurkan" to onSleepWake, "Zona waktu" to onTimezone, "Logout" to onLogout, "Reset sesi" to onReset, "Hapus" to onDelete, "Tambah" to onAdd)
                    .chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowItems.forEach { (label, action) ->
                                Text(
                                    text = label,
                                    fontFamily = NeueEinstellung, fontSize = 13.5.sp,
                                    color = if (label == "Hapus" || label == "Logout") p.bad else p.ink,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(onClick = action)
                                        .padding(vertical = 5.dp),
                                )
                            }
                            if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
            }
        
    }
}

@Composable
fun RenameAccountDialog(
    account: MuseAccount,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val p = NfdColors
    var label by remember { mutableStateOf(account.label) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Ganti nama",
        confirmButton = {
            NfdButton(text = "Simpan", solid = true, onClick = {
                if (label.isBlank()) return@NfdButton
                onSave(label.trim())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            NfdField(value = label, onValueChange = { if (it.length <= 24) label = it }, placeholder = "Nama akun")
        
    }
}

/** v0.4.18 (Bos: "Semua penanda pilihan bikin bulat yg ada di app",
 *  "Jangan kotak"): penanda pilihan lingkaran — terpilih lingkaran
 *  terisi + centang gelap di dalamnya, tidak terpilih lingkaran
 *  kosong. Mengganti Checkbox kotak di semua dialog (Buat grup,
 *  Edit anggota, Broadcast); centang putih di kotak putih lama
 *  membuat status terpilih kelihatan kosong. */
@Composable
private fun RoundSelectMark(checked: Boolean) {
    val p = NfdColors
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) p.gold else Color.Transparent)
            .border(
                1.5.dp,
                if (checked) p.gold else p.inkSoft,
                CircleShape
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                painter = painterResource(R.drawable.ic_dz_check),
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
fun CreateGroupDialog(
    accounts: List<MuseAccount>,
    onDismiss: () -> Unit,
    onCreate: (String, List<String>) -> Unit,
) {
    val p = NfdColors
    var name by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Buat grup",
        confirmButton = {
            NfdButton(text = "Buat grup", solid = true, onClick = {
                if (name.isBlank() || selected.isEmpty()) return@NfdButton
                onCreate(name.trim(), selected.toList())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                NfdField(value = name, onValueChange = { if (it.length <= 32) name = it }, placeholder = "Nama grup")
                Spacer(modifier = Modifier.height(12.dp))
                Text("Anggota", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.inkSoft)
                accounts.forEach { account ->
                    val checked = account.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selected.remove(account.id) else selected.add(account.id)
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        RoundSelectMark(checked = checked)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = account.label,
                            fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.ink,
                        )
                    }
                }
            }
        
    }
}


@Composable
fun EditMembersDialog(
    group: LocalGroup,
    accounts: List<MuseAccount>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    val p = NfdColors
    // v0.4.10 (Bos): tambah/hapus anggota grup yang sudah ada,
    // centang awal = anggota sekarang.
    val selected = remember(group.id) {
        mutableStateListOf<String>().apply { addAll(group.memberIds) }
    }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Edit anggota",
        confirmButton = {
            NfdButton(text = "Simpan", solid = true, onClick = {
                if (selected.isEmpty()) return@NfdButton
                onSave(selected.toList())
            })
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(group.name, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.inkSoft)
                Spacer(modifier = Modifier.height(8.dp))
                accounts.forEach { account ->
                    val checked = account.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selected.remove(account.id) else selected.add(account.id)
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        RoundSelectMark(checked = checked)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = account.label,
                            fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.ink,
                        )
                    }
                }
            }
    }
}

/** v0.4.12 (Bos): dialog Broadcast halaman Chat — pilih akun
 *  (default semua tercentang), tulis pesan, kirim sekali ke
 *  chat pribadi tiap akun terpilih lewat broadcastPrivate. */
@Composable
fun BroadcastDialog(
    accounts: List<MuseAccount>,
    onDismiss: () -> Unit,
    onSend: (List<String>, String) -> Unit,
) {
    val p = NfdColors
    var text by remember { mutableStateOf("") }
    val selected = remember {
        mutableStateListOf<String>().apply { addAll(accounts.map { it.id }) }
    }
    val allSelected = accounts.isNotEmpty() && selected.size == accounts.size
    GlassDialog(
        onDismiss = onDismiss,
        title = "Broadcast",
        confirmButton = {
            NfdButton(
                text = "Kirim ke ${selected.size} akun",
                solid = true,
                enabled = selected.isNotEmpty() && text.isNotBlank(),
                onClick = {
                    if (selected.isEmpty() || text.isBlank()) return@NfdButton
                    onSend(selected.map { "acc:$it" }, text.trim())
                },
            )
        },
        dismissButton = {
            NfdButton(text = "Batal", onClick = onDismiss)
        },
    ) {
        // v0.4.14 (Bos): kolom pesan di atas, daftar akun grid 3
        // kolom di bawahnya (scroll di dalam dialog), tombol tetap.
        Column {
            Text(
                "Kirim ke chat pribadi akun terpilih",
                fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
            )
            Spacer(modifier = Modifier.height(8.dp))
            NfdField(
                value = text,
                onValueChange = { text = it },
                placeholder = "Tulis pesan broadcast…",
                singleLine = false,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .heightIn(max = 264.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                val items: List<MuseAccount?> = listOf(null) + accounts
                items.chunked(3).forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEach { account ->
                            val isAll = account == null
                            val checked = if (isAll) allSelected else account!!.id in selected
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (isAll) {
                                            if (allSelected) selected.clear()
                                            else {
                                                selected.clear()
                                                selected.addAll(accounts.map { it.id })
                                            }
                                        } else if (checked) selected.remove(account!!.id)
                                        else selected.add(account!!.id)
                                    }
                                    .padding(vertical = 2.dp),
                            ) {
                                RoundSelectMark(checked = checked)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isAll) "Semua akun" else account!!.label,
                                    fontFamily = NeueEinstellung,
                                    fontWeight = if (isAll) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 14.sp, color = p.ink,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsRow(
    accounts: List<MuseAccount>,
    agents: List<NfdAgent>,
    groupMessages: List<LocalGroupMessage>,
) {
    val p = NfdColors
    val active = accounts.count { accountStatusOf(it) == "aktif" }
    val avgWeekly = accounts.mapNotNull { it.usageQuota?.weeklyUsedPercent }.let {
        if (it.isEmpty()) null else it.average().toInt()
    }
    val todayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val todayCount = groupMessages.count { it.epochMs >= todayStart }
    // v0.4.57 (Bos): 4 kartu angka jadi satu strip.
    GlassCard(shape = RoundedCornerShape(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "$active/${accounts.size}" to "Akun aktif",
                (if (avgWeekly == null) "—" else "$avgWeekly%") to "Weekly",
                "${agents.count { it.on }}" to "Agen nyala",
                "$todayCount" to "Pesan hari ini",
            ).forEach { (num, label) ->
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = num,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp, color = p.ink, lineHeight = 20.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = label,
                        fontFamily = NeueEinstellung, fontSize = 10.5.sp,
                        color = p.inkSoft, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(num: String, numSmall: String, label: String, modifier: Modifier = Modifier) {
    val p = NfdColors
    GlassCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = num,
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp, color = p.ink, lineHeight = 26.sp,
                )
                if (numSmall.isNotEmpty()) {
                    Text(
                        text = numSmall,
                        fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = p.inkSoft,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                letterSpacing = 0.5.sp,
            )
        }
    }
}

@Composable
private fun SessionRow(label: String, value: String) {
    val p = NfdColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, fontFamily = NeueEinstellung, fontSize = 14.sp, color = p.inkSoft)
        Text(text = value, fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.ink)
    }
}

// ======================================================================
// LAB KACA (seperti Velix): atur blur, opasitas kaca, glow, scrim.
// Perubahan langsung tersimpan + diterapkan ke seluruh UI.
// ======================================================================

@Composable
fun GlassLabDialog(onDismiss: () -> Unit) {
    val p = NfdColors
    val context = LocalContext.current
    val lab = GlassLabState.current
    // Panel INLINE (bukan AlertDialog): dialog memakai window terpisah
    // sehingga Haze tidak bisa blur latar di baliknya. Panel ini
    // dirender di window yang sama dengan sumber Haze (NfdHome),
    // jadi blur backdrop di balik kartu kacanya NYATA.
    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim redup — ketuk untuk tutup.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.15f))
                .clickable(onClick = onDismiss),
        )
        GlassCard(
            shape = RoundedCornerShape(16.dp),
            // Panel di bawah layar: blur-nya slider "Blur latar
            // bawah" (dock sudah dibuang di UI drawer, slider itu
            // kini mengatur panel bawah + composer — nyata berubah).
            blurDpOverride = lab.bottomBlurDpEfektif,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Lab Kaca", fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = p.ink)
                GlassLabSlider(
                    label = "Besar blur",
                    valueText = "${lab.blurDp.toInt()} dp",
                    value = lab.blurDp,
                    range = 0f..40f,
                    onChange = { GlassLabState.update(context, lab.copy(blurDp = it)) },
                )
                GlassLabSlider(
                    label = "Opasitas kaca",
                    valueText = "${(lab.glassAlpha * 100).toInt()}%",
                    value = lab.glassAlpha,
                    range = 0.30f..0.90f,
                    onChange = { GlassLabState.update(context, lab.copy(glassAlpha = it)) },
                )
                // v0.3.12 (Bos): tulisan tetap 0..100%, kekuatan
                // efeknya yang dua kali lipat (lihat NfdTheme).
                GlassLabSlider(
                    label = "Blur latar",
                    valueText = "${(lab.glowAlpha * 100).toInt()}%",
                    value = lab.glowAlpha,
                    range = 0f..1f,
                    onChange = { GlassLabState.update(context, lab.copy(glowAlpha = it)) },
                )
                // v0.1.6: blur wallpaper/background area bawah layar
                // (di belakang dock), terpisah dari "Blur latar".
                GlassLabSlider(
                    label = "Blur latar bawah",
                    valueText = "${lab.bottomBlurDp.toInt()} dp",
                    value = lab.bottomBlurDp,
                    range = 0f..40f,
                    onChange = { GlassLabState.update(context, lab.copy(bottomBlurDp = it)) },
                )
                GlassLabSlider(
                    label = "Bayangan kartu (ngambang)",
                    valueText = "${lab.shadowDp.toInt()} dp",
                    value = lab.shadowDp,
                    range = 0f..36f,
                    onChange = { GlassLabState.update(context, lab.copy(shadowDp = it)) },
                )
                GlassLabSlider(
                    label = "Cahaya tepi atas",
                    valueText = "${(lab.edgeHighlight * 100).toInt()}%",
                    value = lab.edgeHighlight,
                    range = 0f..0.9f,
                    onChange = { GlassLabState.update(context, lab.copy(edgeHighlight = it)) },
                )
                GlassLabSlider(
                    label = "Scrim gelap",
                    valueText = "${(lab.scrimAlpha * 100).toInt()}%",
                    value = lab.scrimAlpha,
                    range = 0f..1f,
                    onChange = { GlassLabState.update(context, lab.copy(scrimAlpha = it)) },
                )
                Text(
                    text = "Scrim tebal + kaca pekat = teks tetap terbaca walau wallpaper tembus samar.",
                    fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                    modifier = Modifier.padding(top = 6.dp),
                )
                // Tema Warna Dinamis ala Salt: saklar, default menyala
                // di Android 12+; mati = aksen kembali ke emas tema.
                // Di bawah 12 saklar nonaktif + keterangan seperti Salt.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tema Warna Dinamis",
                            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp, color = p.ink,
                        )
                        Text(
                            text = "Hanya mendukung sistem Android versi 12 atau lebih baru",
                            fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
                        )
                    }
                    PillSwitch(
                        checked = lab.dynamicTheme,
                        onCheckedChange = { GlassLabState.update(context, lab.copy(dynamicTheme = it)) },
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    NfdButton(
                        text = "Reset",
                        onClick = { GlassLabState.update(context, GlassLab.Default) },
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    NfdButton(text = "Tutup", solid = true, onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun GlassLabSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val p = NfdColors
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.ink)
            Text(text = valueText, fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.gold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = p.gold2,
                activeTrackColor = p.gold2,
                inactiveTrackColor = p.track,
            ),
        )
    }
}

@Composable
private fun ProfileQuotaRow(label: String, percent: Int?) {
    val p = NfdColors
    val lab = LocalGlassLab.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            fontFamily = NeueEinstellung, fontSize = 11.52.sp, color = p.inkSoft,
            modifier = Modifier.width(74.dp), maxLines = 1,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color.White.copy(alpha = 0.13f)),
        ) {
            if (percent != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            Brush.horizontalGradient(
                                if (lab.dynamicTheme) listOf(p.ok, p.ok)
                                else listOf(p.gold, p.gold2)
                            )
                        ),
                )
            }
        }
        Text(
            text = percent?.let { "$it%" } ?: "—",
            fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
            fontSize = 11.52.sp, color = p.ink,
            modifier = Modifier.width(38.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

package com.you.ai

/**
 * v0.4.37 (Bos: "Ngikutin ini ajah npa sih" + "Kalo gw ubah di
 * grub juga berubah"): satu orang = satu kunci di semua tempat
 * (chip anggota, kartu profil, kartu akun, foto profil, gelar).
 * Kunci kanonis = huruf+angka lowercase, alias nama beda total
 * yang tercatat disatukan. Ubah di grup berubah di akun dan
 * sebaliknya karena penyimpanannya kunci yang sama.
 */
object MemberIdentity {
    fun canonicalKey(label: String): String =
        when (val k = label.lowercase().filter { it.isLetterOrDigit() }) {
            "xpermind" -> "experimid"
            "ferrdo" -> "ferdo"
            "rocky" -> "skyzthz"
            // v0.1.23 (Bos: nama+PP ngga keliatan di Youai):
            // registri presiden = orang yang sama dengan akunnya,
            // supaya chip/nama pengirim/PP nyambung walau alias
            // rename tidak ikut backup.
            "soekarno" -> "experimid"
            "soeharto" -> "denzxda"
            "bjhabibie" -> "vinoxda9"
            "gusdur" -> "eosxda"
            "megawati" -> "skyzthz"
            "sby" -> "blackxda"
            "jokowidodo" -> "ferdo"
            "prabowo" -> "nfd"
            else -> k
        }

    /** Semua varian kunci lama orang yang sama (untuk baca/migrasi). */
    fun variantKeys(label: String): List<String> {
        val raw = label.lowercase().filter { it.isLetterOrDigit() }
        val canon = canonicalKey(label)
        val aliases = mapOf(
            "skyzthz" to listOf("skyzthz", "rocky", "megawati"),
            "experimid" to listOf("experimid", "xpermind", "soekarno"),
            "denzxda" to listOf("denzxda", "soeharto"),
            "vinoxda9" to listOf("vinoxda9", "bjhabibie"),
            "eosxda" to listOf("eosxda", "gusdur"),
            "blackxda" to listOf("blackxda", "sby"),
            "ferdo" to listOf("ferdo", "ferrdo", "jokowidodo"),
            "nfd" to listOf("nfd", "prabowo"),
        )[canon].orEmpty()
        return (listOf(canon, raw) + aliases).distinct()
    }

    fun samePerson(a: String, b: String): Boolean {
        val ka = canonicalKey(a)
        return ka.isNotBlank() && ka == canonicalKey(b)
    }
}

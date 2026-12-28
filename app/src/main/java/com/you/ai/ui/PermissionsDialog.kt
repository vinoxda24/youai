package com.you.ai.ui

import androidx.compose.material3.Icon

import androidx.compose.foundation.layout.size

import androidx.compose.ui.res.painterResource

import com.you.ai.R

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Satu halaman izin saat fresh install: notifikasi, baterai
 * tanpa batas, autostart, kamera — acc sekali di sini
 * (v0.4.62, Bos), tidak ada dialog pop-up satu-satu.
 */
@Composable
fun PermissionsOnboardingDialog(
    notificationGranted: Boolean,
    onRequestNotifications: () -> Unit,
    batteryExempt: Boolean,
    onRequestBattery: () -> Unit,
    cameraGranted: Boolean,
    onRequestCamera: () -> Unit,
    showAutostart: Boolean,
    autostartOpened: Boolean,
    onOpenAutostart: () -> Unit,
    onContinue: () -> Unit,
) {
    val p = NfdColors
    GlassDialog(
        onDismiss = {},
        title = "Izin aplikasi",
        confirmButton = {
            NfdButton(text = "Lanjutkan", solid = true, onClick = onContinue)
        },
    ) {
            Column {
                Text(
                    "You Ai butuh beberapa izin supaya rotasi, notifikasi, dan lampiran berjalan:",
                    fontFamily = NeueEinstellung, fontSize = 15.sp, color = p.inkSoft, lineHeight = 22.sp,
                )
                Spacer(modifier = Modifier.height(16.dp))
                PermissionRow(
                    label = "Notifikasi",
                    desc = "Pemberitahuan balasan grup & rotasi.",
                    granted = notificationGranted,
                    onRequest = onRequestNotifications,
                )
                PermissionRow(
                    label = "Baterai",
                    desc = "Baterai tanpa batas: relay & notifikasi tetap jalan walau app tidak dibuka.",
                    granted = batteryExempt,
                    onRequest = onRequestBattery,
                )
                if (showAutostart) {
                    PermissionRow(
                        label = "Autostart",
                        desc = "Relay grup jalan sendiri & notifikasi masuk tanpa membuka app.",
                        granted = autostartOpened,
                        onRequest = onOpenAutostart,
                    )
                }
                PermissionRow(
                    label = "Kamera",
                    desc = "Foto langsung untuk lampiran grup.",
                    granted = cameraGranted,
                    onRequest = onRequestCamera,
                )
            }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    desc: String,
    granted: Boolean,
    onRequest: () -> Unit,
) {
    val p = NfdColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp, color = p.ink,
            )
            Text(
                text = desc,
                fontFamily = NeueEinstellung, fontSize = 13.sp, color = p.inkSoft,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        if (granted) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_dz_check),
                    contentDescription = null, tint = p.ok,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "Aktif",
                    fontFamily = NeueEinstellung, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = p.ok,
                )
            }
        } else {
            NfdButton(text = "Izinkan", onClick = onRequest)
        }
    }
}

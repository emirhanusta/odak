package dev.odak.ui.screens

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.odak.core.Permissions
import dev.odak.service.OdakAdminReceiver
import dev.odak.ui.OdakCard
import dev.odak.ui.PrimaryButton
import dev.odak.ui.theme.C

@Composable
fun SetupScreen(resume: Int, requestVpn: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val usage = remember(resume) { Permissions.usageAccess(context) }
    val access = remember(resume) { Permissions.accessibility(context) }
    val vpn = remember(resume) { Permissions.vpnPrepared(context) }
    val admin = remember(resume) { Permissions.admin(context) }
    val notif = remember(resume) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val battery = remember(resume) {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }

    fun open(intent: Intent) = try { context.startActivity(intent) } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
    val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Kurulum", style = MaterialTheme.typography.headlineMedium)
        Text("Odak'ın çalışması için birkaç izin gerekiyor. Hepsi telefonda kalır; hiçbir veri dışarı gönderilmez.",
            fontSize = 14.sp, color = C.Muted, lineHeight = 20.sp)

        Step(
            1, "Kullanım erişimi", "Hangi uygulamada ne kadar vakit geçirdiğini ve günlük limitleri hesaplamak için.",
            usage, "İzin ver",
        ) { open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))) }

        Step(
            2, "Erişilebilirliği bir kez dene", "Ayarlarda \"Yüklü uygulamalar\" (veya \"İndirilen uygulamalar\") altında Odak'a dokun. " +
                "Anahtar gri ise ya da \"Kısıtlanmış ayar\" uyarısı çıkarsa Tamam de ve geri dön; bu deneme 3. adımdaki menüyü açar.",
            access, "Erişilebilirlik ayarlarını aç",
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        Step(
            3, "Kısıtlı ayarlara izin ver", "Android 13 mağaza dışından kurulan uygulamaların erişilebilirlik iznini kilitler. " +
                "Açılan uygulama bilgisi sayfasında sağ üstteki ⋮ menüsüne dokun, \"Kısıtlı ayarlara izin ver\" seç ve kilidi onayla. " +
                "Menü görünmüyorsa önce 2. adımı yap.",
            access, "Uygulama bilgisini aç",
        ) { open(appDetails) }

        Step(
            4, "Erişilebilirlik servisini aç", "Şimdi Odak'ın anahtarı açılabilir olmalı. Aç ve izni onayla. " +
                "Engelli bir uygulama veya site açıldığı anda engelleme ekranını göstermek için gerekli.",
            access, "Erişilebilirlik ayarlarını aç",
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        Step(5, "Bildirimler", "Site filtresinin açık olduğunu gösteren kalıcı bildirim için.", notif, "İzin ver") {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        Step(6, "Site filtresi (VPN)", "Siteleri engellemek için telefonda yerel bir VPN açılır. Yalnızca DNS sorguları süzülür.", vpn,
            "Filtreyi aç", optional = true) { requestVpn() }

        Step(7, "Pil kısıtlamasını kaldır", "Telefonun Odak'ı arka planda kapatmaması için.", battery, "Ayarları aç", optional = true) {
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
        }

        Step(8, "Kaldırma koruması", "Sıkı mod açıkken Odak'ın kolayca silinmesini önler (cihaz yöneticisi).", admin,
            "Etkinleştir", optional = true) {
            open(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, OdakAdminReceiver::class.java))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Sıkı mod açıkken Odak'ın kaldırılmasını önler."))
        }

        if (Permissions.privateDnsStrict(context)) {
            OdakCard(color = C.AmberDark, padding = 14.dp, radius = 16.dp) {
                Text("Özel DNS belirli bir sunucuya ayarlı; site filtresi bu durumda çalışmaz. Ayarlar > Bağlantılar > Özel DNS'i \"Otomatik\" yap.",
                    fontSize = 13.sp, color = C.Text, lineHeight = 18.sp)
            }
        }

        PrimaryButton(
            if (usage && access) "Tamam" else "Şimdilik geç",
            onClick = onDone,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Step(
    n: Int, title: String, text: String, done: Boolean, action: String, optional: Boolean = false, onClick: () -> Unit,
) {
    OdakCard(padding = 16.dp, radius = 18.dp) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(if (done) C.Mint else C.Surface2),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Outlined.Check, null, tint = C.Bg, modifier = Modifier.size(16.dp))
                else Text("$n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Text)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title + if (optional) " (isteğe bağlı)" else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (!done) Text(text, fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp)
                if (!done) TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(action + " ›", color = C.Mint, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

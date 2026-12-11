package dev.odak.ui.screens

import androidx.compose.material.icons.outlined.Close
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.Permissions
import dev.odak.core.Rules
import dev.odak.data.EscapeMode
import dev.odak.data.OdakState
import dev.odak.data.StrictConfig
import dev.odak.service.OdakAdminReceiver
import dev.odak.ui.OdakCard
import dev.odak.ui.OdakSwitch
import dev.odak.ui.PrimaryButton
import dev.odak.ui.SecondaryButton
import dev.odak.ui.lockedToast
import dev.odak.ui.rememberResumeTick
import dev.odak.ui.theme.C
import dev.odak.ui.toast
import kotlinx.coroutines.delay

const val UNLOCK_TEXT = "Şu an odaklanmak için kendime bir söz verdim. Bu kilidi açıyorum çünkü gerçekten " +
    "gerekli bir işim var, sadece canım sıkıldığı için değil. Bitirdiğimde telefonu bırakıp asıl işime dönüyorum."

@Composable
fun StrictScreen(state: OdakState, onBack: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val resume = rememberResumeTick()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(1000); value = System.currentTimeMillis(); app.actions.completeUnlockIfReady() }
    }
    val locked = Rules.strictLocked(state, now)
    val s = state.strict
    val adminOn = remember(resume) { Permissions.admin(context) }

    fun change(what: String, t: (StrictConfig) -> StrictConfig) {
        if (!app.actions.updateStrict(t)) context.lockedToast(what)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp).clip(CircleShape).background(C.Surface)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Geri", tint = C.Text)
            }
            Text("Sıkı mod", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(if (s.enabled) androidx.compose.ui.graphics.Color(0xFF13261F) else C.Surface)
                .border(1.dp, if (s.enabled) androidx.compose.ui.graphics.Color(0xFF24523F) else C.Line, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (s.enabled) C.Mint else C.Border),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Lock, null, tint = if (s.enabled) C.Bg else C.Muted) }
                Column(Modifier.weight(1f)) {
                    Text(if (s.enabled) "Sıkı mod açık" else "Sıkı mod kapalı", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            locked -> "Aktif oturum ve kurallar bitene kadar gevşetilemez"
                            s.enabled -> "Bir oturum veya program başlayınca kilitler devreye girer"
                            else -> "Kuralları istediğin zaman değiştirebilirsin"
                        }, fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp,
                    )
                }
                OdakSwitch(s.enabled, { on -> if (!app.actions.setStrictEnabled(on)) context.lockedToast("sıkı modu kapatmak") })
            }
            if (state.strictPausedUntil > now) {
                Text("Kilitler ${(state.strictPausedUntil - now) / 60_000 + 1} dk daha askıda.", fontSize = 12.sp, color = C.Amber)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Sıkı modda neler kilitlensin?", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Kısıtlama eklemek her zaman serbest; gevşetmek kilitli.", fontSize = 12.sp, color = C.Muted)
        }
        OdakCard(padding = 4.dp, radius = 18.dp) {
            LockRow("Odak oturumunu erken bitirme", "Süre dolana kadar “Bitir” butonu kapalı", s.lockSession) { v -> change("bu ayar") { it.copy(lockSession = v) } }
            LockRow("Engel listesinden çıkarma", "Uygulama veya site eklenebilir, çıkarılamaz", s.lockList) { v -> change("bu ayar") { it.copy(lockList = v) } }
            LockRow("Programları kapatma veya gevşetme", "Aktif kural bitene kadar düzenlenemez", s.lockRules) { v -> change("bu ayar") { it.copy(lockRules = v) } }
            LockRow("Odak'ın ayar sayfaları", "Uygulama bilgisi, erişilebilirlik ve VPN ayarında Odak açılamaz", s.lockSettings) { v -> change("bu ayar") { it.copy(lockSettings = v) } }
            LockRow("Uygulamayı kaldırma", "Kaldırma penceresi açılınca geri atar", s.lockUninstall) { v -> change("bu ayar") { it.copy(lockUninstall = v) } }
            LockRow("Saat ve tarih ayarları", "Saati ileri alarak kuralı atlatmayı önler", s.lockClock) { v -> change("bu ayar") { it.copy(lockClock = v) } }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Acil durumda kilidi açma", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Ne kadar zahmetli olursa o kadar az kullanırsın. Açılınca kilitler 15 dk askıya alınır.", fontSize = 12.sp, color = C.Muted)
        }
        listOf(
            Triple(EscapeMode.NONE, "Kapalı", "Süre bitene kadar hiçbir yolu yok"),
            Triple(EscapeMode.WAIT, "10 dakika bekle", "İstek 10 dk sonra onaylanır, bu sürede vazgeçebilirsin"),
            Triple(EscapeMode.TYPE, "Uzun bir metni yaz", "Bir paragrafı hatasız yazman gerekir"),
        ).forEach { (mode, title, text) ->
            val sel = s.escape == mode
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Surface)
                    .border(1.dp, if (sel) C.Mint else C.Surface, RoundedCornerShape(14.dp))
                    .clickable { change("kilit açma yolunu kolaylaştırmak") { it.copy(escape = mode) } }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(sel, onClick = { change("kilit açma yolunu kolaylaştırmak") { it.copy(escape = mode) } },
                    colors = RadioButtonDefaults.colors(selectedColor = C.Mint, unselectedColor = C.Border))
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(text, fontSize = 12.sp, color = C.Muted)
                }
            }
        }

        if (locked) EscapePanel(state, now)

        OdakCard(padding = 14.dp, radius = 16.dp, onClick = if (adminOn) null else ({
            context.startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, OdakAdminReceiver::class.java))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Sıkı mod açıkken Odak'ın kaldırılmasını önler."))
        })) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (adminOn) C.MintDark else C.AmberDark),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.VerifiedUser, null, tint = if (adminOn) C.Mint else C.Amber, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(if (adminOn) "Kaldırma koruması açık" else "Kaldırma koruması kapalı", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(if (adminOn) "Cihaz yöneticisi izni sayesinde uygulama doğrudan silinemez."
                    else "Açmak için dokun: cihaz yöneticisi izni ister.", fontSize = 12.sp, color = C.Muted)
                }
            }
        }

        MessageEditor(state.message)
        SuggestionsEditor(state.suggestedApps)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LockRow(title: String, text: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text, fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
        }
        OdakSwitch(value, onChange)
    }
}

@Composable
private fun EscapePanel(state: OdakState, now: Long) {
    val app = OdakApp.instance
    val context = LocalContext.current
    OdakCard(color = C.AmberDark) {
        Text("Kilidi şimdi aç", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        when (state.strict.escape) {
            EscapeMode.NONE -> Text("Kilit açma kapalı. Oturum ve kurallar bitince kilitler kendiliğinden kalkar.",
                fontSize = 13.sp, color = C.Text2)
            EscapeMode.WAIT -> {
                val req = state.unlockRequestAt
                if (req == null) {
                    Text("İsteği başlat, 10 dakika sonra kilitler 15 dk askıya alınır.", fontSize = 13.sp, color = C.Text2)
                    PrimaryButton("10 dakikalık beklemeyi başlat", onClick = { app.actions.requestUnlockWait() })
                } else {
                    val left = (req + Rules.UNLOCK_WAIT_MS - now).coerceAtLeast(0)
                    Text("Kalan bekleme: %02d:%02d".format(left / 60_000, (left / 1000) % 60), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    SecondaryButton("Vazgeç", onClick = { app.actions.cancelUnlock() })
                }
            }
            EscapeMode.TYPE -> {
                var typed by remember { mutableStateOf("") }
                Text(UNLOCK_TEXT, fontSize = 13.sp, color = C.Text2, lineHeight = 19.sp)
                OutlinedTextField(
                    typed, { typed = it }, modifier = Modifier.fillMaxWidth(), minLines = 4,
                    placeholder = { Text("Yukarıdaki metni aynen yaz") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
                )
                PrimaryButton("Kilidi aç", enabled = typed.trim() == UNLOCK_TEXT, onClick = {
                    app.actions.unlockByTyping(); context.toast("Kilitler 15 dk askıya alındı")
                })
            }
        }
    }
}

@Composable
private fun MessageEditor(message: String) {
    val app = OdakApp.instance
    var text by remember(message) { mutableStateOf(message) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Engelleme ekranındaki mesajın", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 2,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
        )
        if (text != message && text.isNotBlank()) {
            SecondaryButton("Mesajı kaydet", onClick = { app.store.update { it.copy(message = text.trim()) } })
        }
    }
}

/** Engel ekranında "bunun yerine" tek dokunuşla açılacak uygulamalar (en fazla 2). */
@Composable
internal fun SuggestionsEditor(selected: List<String>) {
    val app = OdakApp.instance
    var picking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Engel ekranında önerilen uygulamalar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text("Engellenen bir uygulamayı açınca, yerine bunlara tek dokunuşla geçebilirsin (ör. dil öğrenme, kitap). En fazla 2 tane.",
            fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
        selected.forEach { pkg ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Surface).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                dev.odak.ui.AppIcon(pkg, 34.dp)
                Text(app.catalog.label(pkg), fontSize = 15.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { app.store.update { it.copy(suggestedApps = it.suggestedApps - pkg) } }) {
                    Icon(androidx.compose.material.icons.Icons.Outlined.Close, contentDescription = "Kaldır", tint = C.Muted)
                }
            }
        }
        if (selected.size < 2) SecondaryButton("+ Uygulama ekle", onClick = { picking = true })
    }
    if (picking) AppPicker(onDismiss = { picking = false }) { a ->
        app.store.update { st ->
            if (a.pkg in st.suggestedApps || a.pkg in st.blockedApps) st
            else st.copy(suggestedApps = (st.suggestedApps + a.pkg).take(2))
        }
        picking = false
    }
}

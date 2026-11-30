package com.example.dnsshield

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

private val Background = Color(0xFF070B16)
private val Panel = Color(0xFF101A2B)
private val PanelAlt = Color(0xFF0C1423)
private val Stroke = Color(0xFF203652)
private val Blue = Color(0xFF2F8CFF)
private val Cyan = Color(0xFF44C8F5)
private val Muted = Color(0xFF91A4BD)
private val MainText = Color(0xFFF2F7FF)
private val Green = Color(0xFF37D39A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(7, 11, 22)
        setContent { DnsShieldApp() }
    }
}

@Composable
private fun DnsShieldApp() {
    val context = LocalContext.current
    val preferences = remember { DnsPreferences(context) }

    var language by remember { mutableStateOf(preferences.language) }
    var selectedProfileId by remember { mutableStateOf(preferences.profileId) }
    var customPrimary by remember { mutableStateOf(preferences.customPrimary) }
    var customSecondary by remember { mutableStateOf(preferences.customSecondary) }
    var blockAds by remember { mutableStateOf(preferences.adBlocking) }
    var blockTrackers by remember { mutableStateOf(preferences.trackerBlocking) }
    var feedback by remember { mutableStateOf("") }

    val running by DnsVpnService.isRunning.collectAsState()
    val queryCount by DnsVpnService.queryCount.collectAsState()
    val blockedCount by DnsVpnService.blockedCount.collectAsState()
    val serviceError by DnsVpnService.statusMessage.collectAsState()
    val isFa = language == "fa"

    // Keep resolver and filter changes in sync without disconnecting the local VPN.
    LaunchedEffect(running, selectedProfileId, customPrimary, customSecondary, blockAds, blockTrackers) {
        if (running) {
            val profile = if (selectedProfileId == DnsPreferences.CUSTOM_PROFILE_ID) {
                DnsProfile(DnsPreferences.CUSTOM_PROFILE_ID, "Custom DNS", "", customPrimary, customSecondary)
            } else {
                builtInProfiles.firstOrNull { it.id == selectedProfileId } ?: builtInProfiles.first()
            }
            val update = Intent(context, DnsVpnService::class.java).apply {
                action = DnsVpnService.ACTION_UPDATE_CONFIG
                putExtra(DnsVpnService.EXTRA_PRIMARY, profile.primary)
                putExtra(DnsVpnService.EXTRA_SECONDARY, profile.secondary.ifBlank { profile.primary })
                putExtra(DnsVpnService.EXTRA_BLOCK_ADS, blockAds)
                putExtra(DnsVpnService.EXTRA_BLOCK_TRACKERS, blockTrackers)
            }
            context.startService(update)
        }
    }

    val activeProfile = if (selectedProfileId == DnsPreferences.CUSTOM_PROFILE_ID) {
        DnsProfile(
            id = DnsPreferences.CUSTOM_PROFILE_ID,
            title = if (isFa) "DNS اختصاصی" else "Custom DNS",
            subtitle = if (isFa) "سرورهای دلخواه شما" else "Your own DNS servers",
            primary = customPrimary,
            secondary = customSecondary
        )
    } else {
        builtInProfiles.firstOrNull { it.id == selectedProfileId } ?: builtInProfiles.first()
    }

    val startVpn: () -> Unit = {
        val intent = Intent(context, DnsVpnService::class.java).apply {
            putExtra(DnsVpnService.EXTRA_PRIMARY, activeProfile.primary)
            putExtra(DnsVpnService.EXTRA_SECONDARY, activeProfile.secondary.ifBlank { activeProfile.primary })
            putExtra(DnsVpnService.EXTRA_BLOCK_ADS, blockAds)
            putExtra(DnsVpnService.EXTRA_BLOCK_TRACKERS, blockTrackers)
        }
        ContextCompat.startForegroundService(context, intent)
        feedback = if (isFa) "درخواست اتصال ارسال شد" else "Connection request sent"
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpn()
        } else {
            feedback = if (isFa) "مجوز VPN داده نشد" else "VPN permission was not granted"
        }
    }

    MaterialTheme {
        CompositionLocalProvider(
            LocalLayoutDirection provides if (isFa) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF0A1830), Background, Background)
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Header(
                            isFa = isFa,
                            language = language,
                            onLanguageChange = {
                                language = it
                                preferences.language = it
                            }
                        )

                        ConnectionCard(
                            isFa = isFa,
                            running = running,
                            profileName = activeProfile.title,
                            onToggle = {
                                if (running) {
                                    context.startService(
                                        Intent(context, DnsVpnService::class.java)
                                            .setAction(DnsVpnService.ACTION_STOP)
                                    )
                                    feedback = if (isFa) "اتصال قطع شد" else "Disconnected"
                                } else if (!isValidIpAddress(activeProfile.primary)) {
                                    feedback = if (isFa) "آدرس DNS اصلی معتبر نیست" else "Primary DNS address is invalid"
                                } else {
                                    val permissionIntent = VpnService.prepare(context)
                                    if (permissionIntent != null) {
                                        vpnPermissionLauncher.launch(permissionIntent)
                                    } else {
                                        startVpn()
                                    }
                                }
                            }
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StatCard(
                                modifier = Modifier.weight(1f),
                                label = if (isFa) "درخواست‌های DNS" else "DNS requests",
                                value = queryCount.toString(),
                                icon = { Icon(Icons.Rounded.Dns, null, tint = Cyan) }
                            )
                            StatCard(
                                modifier = Modifier.weight(1f),
                                label = if (isFa) "دامنه‌های مسدودشده" else "Blocked domains",
                                value = blockedCount.toString(),
                                icon = { Icon(Icons.Rounded.Security, null, tint = Green) }
                            )
                        }

                        SectionTitle(
                            if (isFa) "انتخاب سرویس DNS" else "DNS provider",
                            if (isFa) "یکی از سرویس‌های آماده را انتخاب کن" else "Choose a predefined resolver"
                        )
                        builtInProfiles.forEach { profile ->
                            ProfileCard(
                                profile = profile,
                                selected = selectedProfileId == profile.id,
                                isFa = isFa,
                                onClick = {
                                    selectedProfileId = profile.id
                                    preferences.profileId = profile.id
                                    feedback = if (isFa) "${profile.title} انتخاب شد" else "${profile.title} selected"
                                }
                            )
                        }

                        CustomDnsCard(
                            isFa = isFa,
                            primary = customPrimary,
                            secondary = customSecondary,
                            onPrimaryChange = { customPrimary = it },
                            onSecondaryChange = { customSecondary = it },
                            onSave = {
                                if (!isValidIpAddress(customPrimary)) {
                                    feedback = if (isFa) "IP اصلی معتبر نیست" else "Primary IP address is not valid"
                                } else if (customSecondary.isNotBlank() && !isValidIpAddress(customSecondary)) {
                                    feedback = if (isFa) "IP دوم معتبر نیست" else "Secondary IP address is not valid"
                                } else {
                                    preferences.customPrimary = customPrimary
                                    preferences.customSecondary = customSecondary
                                    preferences.profileId = DnsPreferences.CUSTOM_PROFILE_ID
                                    selectedProfileId = DnsPreferences.CUSTOM_PROFILE_ID
                                    feedback = if (isFa) "DNS اختصاصی ذخیره شد" else "Custom DNS saved"
                                }
                            }
                        )

                        SectionTitle(
                            if (isFa) "محافظت و حریم خصوصی" else "Protection & privacy",
                            if (isFa) "فیلترها در زمان اتصال اعمال می‌شوند" else "Filters apply while connected"
                        )
                        FilterSwitchCard(
                            title = if (isFa) "مسدودسازی تبلیغات" else "Block ads",
                            description = if (isFa) "مسدودکردن دامنه‌های تبلیغاتی شناخته‌شده" else "Block known advertising domains",
                            checked = blockAds,
                            onCheckedChange = {
                                blockAds = it
                                preferences.adBlocking = it
                            }
                        )
                        FilterSwitchCard(
                            title = if (isFa) "مسدودسازی ردیاب‌ها" else "Block trackers",
                            description = if (isFa) "فیلترکردن برخی دامنه‌های تحلیل و ردیابی" else "Filter selected analytics and tracking domains",
                            checked = blockTrackers,
                            onCheckedChange = {
                                blockTrackers = it
                                preferences.trackerBlocking = it
                            }
                        )

                        if (feedback.isNotBlank() || serviceError != null) {
                            InfoCard(
                                text = serviceError ?: feedback,
                                isWarning = serviceError != null
                            )
                        }

                        InfoCard(
                            text = if (isFa) {
                                "نسخه آزمایشی: فقط DNS روی IPv4/UDP را فیلتر می‌کند. این برنامه VPN تغییر IP نیست؛ درخواست DNS به سرور انتخابی با UDP معمولی ارسال می‌شود."
                            } else {
                                "MVP note: this build handles IPv4/UDP DNS only. It is not an IP-masking VPN; upstream DNS requests use regular UDP."
                            },
                            isWarning = false
                        )

                        Text(
                            text = "DNS SHIELD  •  v1.0.0",
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
                            color = Muted,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            letterSpacing = 1.4.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(
    isFa: Boolean,
    language: String,
    onLanguageChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(
                    Brush.linearGradient(listOf(Blue, Color(0xFF1754B8))),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Security, contentDescription = null, tint = Color.White, modifier = Modifier.size(29.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("DNS Shield", color = MainText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                if (isFa) "مدیریت هوشمند DNS و حریم خصوصی" else "Smart DNS & privacy control",
                color = Muted,
                fontSize = 12.sp
            )
        }
        Row(
            modifier = Modifier
                .background(Panel, RoundedCornerShape(14.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            LanguageChip("FA", language == "fa") { onLanguageChange("fa") }
            LanguageChip("EN", language == "en") { onLanguageChange("en") }
        }
    }
}

@Composable
private fun LanguageChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Blue.copy(alpha = 0.22f) else Color.Transparent,
            contentColor = if (selected) Color.White else Muted
        ),
        shape = RoundedCornerShape(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp),
        modifier = Modifier.height(32.dp)
    ) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
    }
}

@Composable
private fun ConnectionCard(
    isFa: Boolean,
    running: Boolean,
    profileName: String,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, if (running) Blue.copy(alpha = 0.65f) else Stroke),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .background(
                        if (running) Blue.copy(alpha = 0.18f) else Color(0xFF1A2A40),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (running) Icons.Rounded.Lock else Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = if (running) Cyan else Muted,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = when {
                    running && isFa -> "محافظت فعال است"
                    running -> "Protection is active"
                    isFa -> "اتصال برقرار نیست"
                    else -> "Not connected"
                },
                color = MainText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (running) {
                    if (isFa) "در حال استفاده از $profileName" else "Using $profileName"
                } else {
                    if (isFa) "برای فعال‌کردن DNS امن، اتصال را روشن کن" else "Connect to enable DNS filtering"
                },
                color = Muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (running) Color(0xFF263B56) else Blue,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null)
                Spacer(Modifier.width(9.dp))
                Text(
                    text = if (running) {
                        if (isFa) "قطع اتصال" else "DISCONNECT"
                    } else {
                        if (isFa) "اتصال و فعال‌سازی" else "CONNECT & PROTECT"
                    },
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .size(7.dp)
                        .background(if (running) Green else Muted, CircleShape)
                )
                Text(
                    if (running) {
                        if (isFa) "VPN محلی روشن" else "Local VPN is on"
                    } else {
                        if (isFa) "آماده اتصال" else "Ready to connect"
                    },
                    color = Muted,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    icon: @Composable () -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Stroke),
        colors = CardDefaults.cardColors(containerColor = PanelAlt)
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                icon()
                Text(label, color = Muted, fontSize = 11.sp)
            }
            Text(value, color = MainText, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun ProfileCard(
    profile: DnsProfile,
    selected: Boolean,
    isFa: Boolean,
    onClick: () -> Unit
) {
    val subtitle = when (profile.id) {
        "cloudflare" -> if (isFa) "سریع و متمرکز بر حریم خصوصی" else "Fast and privacy-focused"
        "google" -> if (isFa) "سرویس عمومی و پایدار" else "Reliable public DNS"
        "adguard" -> if (isFa) "فیلتر تبلیغات و ردیاب در سطح DNS" else "DNS-level ad and tracker filtering"
        else -> profile.subtitle
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (selected) Blue else Stroke),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) Color(0xFF122744) else Panel
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(42.dp).background(Color(0xFF192B45), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Dns, contentDescription = null, tint = Cyan)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(profile.title, color = MainText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, color = Muted, fontSize = 10.sp)
                Text("${profile.primary}  •  ${profile.secondary}", color = Color(0xFFB8D7FF), fontSize = 10.sp)
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = Cyan)
            }
        }
    }
}

@Composable
private fun CustomDnsCard(
    isFa: Boolean,
    primary: String,
    secondary: String,
    onPrimaryChange: (String) -> Unit,
    onSecondaryChange: (String) -> Unit,
    onSave: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Stroke),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Language, contentDescription = null, tint = Cyan)
                Text(
                    if (isFa) "DNS اختصاصی" else "Custom DNS",
                    color = MainText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
            Text(
                if (isFa) "آدرس IPv4 یا IPv6 سرورهای DNS را وارد کن" else "Enter IPv4 or IPv6 resolver addresses",
                color = Muted,
                fontSize = 11.sp
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                DnsInput(
                    value = primary,
                    onValueChange = onPrimaryChange,
                    label = if (isFa) "DNS اصلی" else "Primary DNS"
                )
                DnsInput(
                    value = secondary,
                    onValueChange = onSecondaryChange,
                    label = if (isFa) "DNS دوم (اختیاری)" else "Secondary DNS (optional)"
                )
            }
            OutlinedButton(
                onClick = onSave,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Blue),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
            ) {
                Text(if (isFa) "ذخیره و انتخاب DNS اختصاصی" else "SAVE & USE CUSTOM DNS", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DnsInput(value: String, onValueChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        shape = RoundedCornerShape(13.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MainText,
            unfocusedTextColor = MainText,
            focusedBorderColor = Blue,
            unfocusedBorderColor = Stroke,
            focusedLabelColor = Cyan,
            unfocusedLabelColor = Muted,
            cursorColor = Cyan
        )
    )
}

@Composable
private fun FilterSwitchCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        border = BorderStroke(1.dp, Stroke),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(38.dp).background(Color(0xFF192B45), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = Cyan, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = MainText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(description, color = Muted, fontSize = 10.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Blue,
                    uncheckedThumbColor = Muted,
                    uncheckedTrackColor = Color(0xFF26384F)
                )
            )
        }
    }
}

@Composable
private fun InfoCard(text: String, isWarning: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, if (isWarning) Color(0xFF7F5A2A) else Stroke),
        colors = CardDefaults.cardColors(
            containerColor = if (isWarning) Color(0xFF2B2116) else PanelAlt
        )
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(14.dp),
            color = if (isWarning) Color(0xFFFFD69A) else Muted,
            fontSize = 11.sp,
            lineHeight = 17.sp
        )
    }
}

package com.makapp.android.ui.settings

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.makapp.android.BuildConfig
import com.makapp.android.ui.theme.AccentAmber
import com.makapp.android.ui.theme.BgPage
import com.makapp.android.ui.theme.HairlineBorder
import com.makapp.android.ui.theme.MakAppTextStyles
import com.makapp.android.ui.theme.SemanticNegative
import com.makapp.android.ui.theme.SemanticPositive
import com.makapp.android.ui.theme.SurfaceCard
import com.makapp.android.ui.theme.SurfaceRaised
import com.makapp.android.ui.theme.TextMuted
import com.makapp.android.ui.theme.TextPrimary
import com.makapp.android.ui.theme.TextSecondary

private val SyncIntervalOptions = listOf(1, 2, 6, 12)

private enum class PendingReminderAction {
    ENABLE_REMINDER,
    SEND_TEST,
}

private fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingReminderAction by remember { mutableStateOf<PendingReminderAction?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingReminderAction
        pendingReminderAction = null
        if (granted) {
            when (action) {
                PendingReminderAction.ENABLE_REMINDER -> viewModel.onWalletReminderEnabledChange(true)
                PendingReminderAction.SEND_TEST -> viewModel.sendTestWalletReminder(context)
                null -> Unit
            }
        } else {
            viewModel.onWalletReminderPermissionDenied()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(BgPage)
            .imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Ayarlar",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "Veri kaynakları ve arka plan senkronizasyonu",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }

        item(key = "youtube_group") {
            SettingsGroupCard(title = "YouTube Data API v3") {
                StudioInputField(
                    label = "API anahtarı",
                    value = uiState.youtubeApiKey,
                    onValueChange = viewModel::onYoutubeApiKeyChange,
                    placeholder = "AIza...",
                    isSecret = true,
                )
                StudioInputField(
                    label = "Kanal kimliği veya @kullanıcıadı",
                    value = uiState.youtubeChannelInput,
                    onValueChange = viewModel::onYoutubeChannelInputChange,
                    placeholder = "@kanaladi veya UC...",
                )
            }
        }

        item(key = "instagram_group") {
            SettingsGroupCard(title = "Instagram (Resmi API)") {
                StudioInputField(
                    label = "Instagram Access Token",
                    value = uiState.instagramAccessToken,
                    onValueChange = viewModel::onInstagramAccessTokenChange,
                    placeholder = "IGA... veya EAA...",
                    isSecret = true,
                )
                StudioInputField(
                    label = "Instagram Hesap ID (EAA token için)",
                    value = uiState.instagramAccountId,
                    onValueChange = viewModel::onInstagramAccountIdChange,
                    placeholder = "17841479861831553",
                )
                StudioInputField(
                    label = "Instagram Kullanıcı Adı (Opsiyonel)",
                    value = uiState.instagramUsername,
                    onValueChange = viewModel::onInstagramUsernameChange,
                    placeholder = "kullaniciadi",
                )
                Text(
                    text = "EAA token kullanıyorsan Meta panelindeki 1784... ile başlayan Instagram Hesap ID'yi gir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }

        item(key = "tiktok_group") {
            SettingsGroupCard(title = "TikTok (Resmi Display API)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.isTikTokConnected) SemanticPositive else TextMuted,
                                ),
                        )
                        Text(
                            text = if (uiState.isTikTokConnected) {
                                "TikTok bağlı (otomatik yenilenir)"
                            } else {
                                "Henüz bağlı değil"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isTikTokConnected) SemanticPositive else TextSecondary,
                        )
                    }
                    if (uiState.isTikTokConnected) {
                        Text(
                            text = "Bağlantıyı kes",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button, onClick = viewModel::disconnectTikTok)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }

                StudioInputField(
                    label = "Client Key",
                    value = uiState.tiktokClientKey,
                    onValueChange = viewModel::onTiktokClientKeyChange,
                    placeholder = "sbaw...",
                )
                StudioInputField(
                    label = "Client Secret",
                    value = uiState.tiktokClientSecret,
                    onValueChange = viewModel::onTiktokClientSecretChange,
                    placeholder = "...",
                    isSecret = true,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceRaised)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(enabled = !uiState.isConnectingTikTok, role = Role.Button) {
                            val authUrl = viewModel.buildTikTokAuthUrl() ?: return@clickable
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "1. Tarayıcıda TikTok ile Bağlan",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentAmber,
                    )
                }

                StudioInputField(
                    label = "2. Yönlendirme Linki veya Kod",
                    value = uiState.tiktokCallbackInput,
                    onValueChange = viewModel::onTiktokCallbackInputChange,
                    placeholder = "https://.../callback?code=...",
                )

                val canConnect = !uiState.isConnectingTikTok &&
                    uiState.tiktokClientKey.isNotBlank() &&
                    uiState.tiktokClientSecret.isNotBlank() &&
                    uiState.tiktokCallbackInput.isNotBlank()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (canConnect) AccentAmber else SurfaceRaised)
                        .border(
                            width = 1.dp,
                            color = if (canConnect) AccentAmber else HairlineBorder,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable(
                            enabled = canConnect,
                            role = Role.Button,
                            onClick = viewModel::connectTikTokWithCode,
                        )
                        .alpha(if (canConnect || uiState.isConnectingTikTok) 1f else 0.6f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (uiState.isConnectingTikTok) "Bağlanıyor..." else "Bağlantıyı Tamamla",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (canConnect) BgPage else TextMuted,
                    )
                }

                uiState.tiktokConnectMessage?.let { msg ->
                    val tone = uiState.tiktokConnectTone ?: SyncFeedbackTone.PARTIAL
                    FeedbackStatusBanner(
                        message = msg,
                        tone = tone,
                        backgroundColor = SurfaceRaised,
                    )
                }

                StudioInputField(
                    label = "TikTok Kullanıcı Adı (Yedek)",
                    value = uiState.tiktokUsername,
                    onValueChange = viewModel::onTiktokUsernameChange,
                    placeholder = "kullaniciadi",
                )
            }
        }

        item(key = "apify_group") {
            SettingsGroupCard(title = "Apify (Opsiyonel Yedek)") {
                StudioInputField(
                    label = "Apify Token",
                    value = uiState.apifyToken,
                    onValueChange = viewModel::onApifyTokenChange,
                    placeholder = "apify_api_...",
                    isSecret = true,
                )
                Text(
                    text = "Resmi API token'ı yoksa ücretsiz sayfa okuyucu ve ardından Apify yedek olarak çalışır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }

        item(key = "hane_wallet_group") {
            SettingsGroupCard(title = "Hane App (Cüzdan)") {
                StudioInputField(
                    label = "Project ID",
                    value = uiState.firebaseProjectId,
                    onValueChange = viewModel::onFirebaseProjectIdChanged,
                    placeholder = "hane-app-...",
                )
                StudioInputField(
                    label = "Firebase Web API Key",
                    value = uiState.firebaseApiKey,
                    onValueChange = viewModel::onFirebaseApiKeyChanged,
                    placeholder = "AIza...",
                    isSecret = true,
                )
                Text(
                    text = "HaneApp Firestore (hane_vaults/main_data) ile senkronize edilir",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }

        item(key = "wallet_reminder_group") {
            SettingsGroupCard(title = "Harcama Hatırlatıcısı") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Günlük harcama bildirimi",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Bugün harcama yaptın mı? Hemen giriş yap.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                    Switch(
                        checked = uiState.walletReminderEnabled,
                        onCheckedChange = { checked ->
                            if (!checked) {
                                viewModel.onWalletReminderEnabledChange(false)
                            } else if (hasNotificationPermission(context)) {
                                viewModel.onWalletReminderEnabledChange(true)
                            } else {
                                pendingReminderAction = PendingReminderAction.ENABLE_REMINDER
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgPage,
                            checkedTrackColor = AccentAmber,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = SurfaceRaised,
                            uncheckedBorderColor = HairlineBorder,
                        ),
                    )
                }

                val formattedReminderTime = String.format(
                    java.util.Locale.US,
                    "%02d:%02d",
                    uiState.walletReminderHour,
                    uiState.walletReminderMinute,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceRaised)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) {
                            TimePickerDialog(
                                context,
                                { _, hour, minute ->
                                    viewModel.onWalletReminderTimeChange(hour, minute)
                                },
                                uiState.walletReminderHour,
                                uiState.walletReminderMinute,
                                true,
                            ).show()
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Bildirim saati",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Text(
                        text = formattedReminderTime,
                        style = MakAppTextStyles.tabularCell.copy(color = AccentAmber),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceRaised)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) {
                            if (hasNotificationPermission(context)) {
                                viewModel.sendTestWalletReminder(context)
                            } else {
                                pendingReminderAction = PendingReminderAction.SEND_TEST
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Test bildirimi gönder",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                }

                uiState.walletReminderStatusMessage?.let { statusMsg ->
                    Text(
                        text = statusMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }

        item(key = "sync_interval_group") {
            SettingsGroupCard(title = "Yenileme sıklığı") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SyncIntervalOptions.forEach { hours ->
                        val selected = uiState.syncIntervalHours == hours
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceRaised)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) AccentAmber else HairlineBorder,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable(role = Role.RadioButton) {
                                    viewModel.onSyncIntervalChange(hours)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$hours sa",
                                style = MakAppTextStyles.tabularCell.copy(
                                    color = if (selected) TextPrimary else TextSecondary,
                                ),
                            )
                        }
                    }
                }
            }
        }

        item(key = "save_action") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TextPrimary)
                        .clickable(
                            enabled = !uiState.isSaving,
                            role = Role.Button,
                            onClick = viewModel::saveAndSync,
                        )
                        .alpha(if (uiState.isSaving) 0.6f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (uiState.isSaving) {
                            "Kaydediliyor ve senkronize ediliyor..."
                        } else {
                            "Kaydet ve senkronize et"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = BgPage,
                    )
                }

                uiState.syncFeedback?.let { feedback ->
                    FeedbackStatusBanner(
                        message = feedback.message,
                        tone = feedback.tone,
                        backgroundColor = SurfaceCard,
                    )
                }
            }
        }

        item(key = "app_update_group") {
            SettingsGroupCard(title = "Uygulama ve Güncelleme") {
                Text(
                    text = "Sürüm v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MakAppTextStyles.tabularMuted,
                    color = TextMuted,
                )

                val checkEnabled = !uiState.isCheckingUpdate && !uiState.isDownloadingUpdate
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceRaised)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = checkEnabled,
                            role = Role.Button,
                            onClick = viewModel::checkForUpdates,
                        )
                        .alpha(if (checkEnabled) 1f else 0.6f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (uiState.isCheckingUpdate) {
                            "Denetleniyor..."
                        } else {
                            "Güncellemeleri denetle"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                }

                uiState.availableRelease?.let { release ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Yeni sürüm: v${release.versionName}",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                        if (release.notes.isNotBlank()) {
                            Text(
                                text = release.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        val downloadEnabled = !uiState.isDownloadingUpdate
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AccentAmber)
                                .clickable(
                                    enabled = downloadEnabled,
                                    role = Role.Button,
                                    onClick = { viewModel.downloadAndInstallUpdate(context) },
                                )
                                .alpha(if (downloadEnabled) 1f else 0.7f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (uiState.isDownloadingUpdate) {
                                    "İndiriliyor... %${uiState.downloadProgress ?: 0}"
                                } else {
                                    "İndir ve yükle"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = BgPage,
                            )
                        }
                    }
                }

                val statusMessage = uiState.updateStatusMessage
                val statusTone = uiState.updateStatusTone
                if (statusMessage != null && statusTone != null) {
                    FeedbackStatusBanner(
                        message = statusMessage,
                        tone = statusTone,
                        backgroundColor = SurfaceRaised,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedbackStatusBanner(
    message: String,
    tone: SyncFeedbackTone,
    backgroundColor: Color,
) {
    val dotColor = when (tone) {
        SyncFeedbackTone.SUCCESS -> SemanticPositive
        SyncFeedbackTone.PARTIAL -> AccentAmber
        SyncFeedbackTone.ERROR -> SemanticNegative
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
        )
        content()
    }
}

@Composable
private fun StudioInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isSecret: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    var isRevealed by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceRaised)
                .border(
                    width = 1.dp,
                    color = if (isFocused) AccentAmber else HairlineBorder,
                    shape = RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                    cursorBrush = SolidColor(AccentAmber),
                    visualTransformation = if (isSecret && !isRevealed) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isSecret) KeyboardType.Password else KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            isFocused = focusState.isFocused
                        },
                )
            }

            if (isSecret) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { isRevealed = !isRevealed },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isRevealed) {
                            Icons.Outlined.VisibilityOff
                        } else {
                            Icons.Outlined.Visibility
                        },
                        contentDescription = if (isRevealed) "Gizle" else "Göster",
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

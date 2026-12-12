package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DisplaySettings
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DeviceProfile
import com.example.model.GuardianRuntimeState
import com.example.model.ShizukuConnectionState
import com.example.ui.NashUiState
import com.example.ui.components.MetricPill
import com.example.ui.components.MonochromeToggleRow
import com.example.ui.components.NashSurfaceCard
import com.example.ui.components.SectionHeaderLabel
import com.example.ui.components.TelemetryRingGauge
import java.util.Locale

@Composable
fun DashboardScreen(
    state: NashUiState,
    onRequestShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRefreshStatus: () -> Unit,
    onApplyOptimization: () -> Unit,
    onRestoreDefaults: () -> Unit,
    onApplyAndLaunchGame: (String) -> Unit,
    onToggleAutoActivate: (Boolean) -> Unit,
    onHealDisplayScale: () -> Unit,
    onSelectProfile: (DeviceProfile) -> Unit,
    onApplyProfilePreset: (DeviceProfile) -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inspected = state.inspectedProfile ?: state.detectedProfile

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Editorial Top Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NASH FLAG",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${state.detectedProfile?.displayName ?: "Android Device"}  •  ${state.telemetry.abi.ifBlank { "arm64" }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onRefreshStatus,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("refresh_status_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Lam moi trang thai",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Contrast,
                            contentDescription = "Chuyen giao dien sang toi",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        // Shizuku Authorization Card
        item {
            val isReady = state.shizukuState == ShizukuConnectionState.READY
            NashSurfaceCard(highlighted = isReady) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isReady) Icons.Outlined.VerifiedUser else Icons.Outlined.Security,
                            contentDescription = "Trang thai Shizuku",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Column {
                            Text(
                                text = when (state.shizukuState) {
                                    ShizukuConnectionState.READY -> "SHIZUKU SAN SANG"
                                    ShizukuConnectionState.CONNECTED_UNBOUND -> "DANG KET NOI SERVICE"
                                    ShizukuConnectionState.PERMISSION_REQUIRED -> "CAN CAP QUYEN SHIZUKU"
                                    ShizukuConnectionState.PERMISSION_DENIED -> "BI TU CHOI QUYEN"
                                    ShizukuConnectionState.NOT_RUNNING -> "SHIZUKU CHUA CHAY"
                                    ShizukuConnectionState.NOT_INSTALLED -> "CHUA CAI SHIZUKU"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = state.shizukuVersionLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!isReady) {
                        Button(
                            onClick = {
                                when (state.shizukuState) {
                                    ShizukuConnectionState.NOT_RUNNING,
                                    ShizukuConnectionState.NOT_INSTALLED -> onOpenShizuku()
                                    else -> onRequestShizuku()
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("shizuku_auth_button"),
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = when (state.shizukuState) {
                                    ShizukuConnectionState.NOT_RUNNING -> "Mo Shizuku"
                                    ShizukuConnectionState.NOT_INSTALLED -> "Kiem tra"
                                    else -> "Uy quyen"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) {
                            Text(
                                text = "ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Real-time Telemetry & Headroom Card
        item {
            NashSurfaceCard {
                SectionHeaderLabel(code = "01", title = "TELEMETRY THOI GIAN THUC")
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TelemetryRingGauge(
                        score = state.analysis.headroomScore,
                        label = "HEADROOM"
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricPill(
                                label = "NHIET DO",
                                value = "${String.format(Locale.US, "%.1f", state.telemetry.effectiveTempCelsius)}°C",
                                modifier = Modifier.weight(1f)
                            )
                            MetricPill(
                                label = "CPU LOAD",
                                value = "${state.telemetry.cpuLoadPercent}%",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricPill(
                                label = "RAM TRONG",
                                value = "${state.telemetry.availableRamMb} MB",
                                modifier = Modifier.weight(1f)
                            )
                            MetricPill(
                                label = "TAI GPU",
                                value = "-${state.analysis.gpuFillSavingsPercent}%",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.telemetry.engineSource,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = state.analysis.strategyCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Primary Optimization Controls (Per-App Isolation + Smart Auto-Activate)
        item {
            val runtimeBadge = when (state.guardianRuntimeState) {
                GuardianRuntimeState.ACTIVE_SESSION -> "DANG TOI UU TRONG GAME"
                GuardianRuntimeState.STANDBY_WATCHING -> "WATCHDOG DANG CHO GAME"
                GuardianRuntimeState.IDLE -> "DIEU KHIEN NHANH"
            }
            NashSurfaceCard(highlighted = state.isOptimizationActive || configFlag(state.guardianRuntimeState)) {
                SectionHeaderLabel(code = "02", title = runtimeBadge)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Chi lam mo & ep Game Driver rieng cho 3 ban Free Fire; giu nguyen 100% man hinh dien thoai ben ngoai.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                MonochromeToggleRow(
                    title = "Tu Kich Hoat Khi Vao Free Fire",
                    subtitle = "Tu dong bat lam mo pixel + Game Driver khi vao game va tu tra ve mac dinh khi thoat.",
                    checked = state.config.autoActivateOnGameLaunch,
                    onCheckedChange = onToggleAutoActivate,
                    testTag = "dashboard_auto_activate_switch"
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onApplyOptimization,
                        enabled = !state.isApplying,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("apply_optimization_button"),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (state.isApplying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = if (state.isOptimizationActive) "Cap Nhat" else "Kich Hoat",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = onRestoreDefaults,
                        enabled = !state.isApplying,
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .testTag("restore_defaults_button"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Khoi Phuc",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                // Quick launch installed Free Fire editions (auto-applies + refreshes surface)
                val installed = state.installedGames.filter { it.isInstalled }
                AnimatedVisibility(visible = installed.isNotEmpty()) {
                    Column {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "AP DUNG & KHOI DONG LAI GAME DE NHAN DO HOA PIXEL",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            installed.forEach { game ->
                                OutlinedButton(
                                    onClick = { onApplyAndLaunchGame(game.edition.packageName) },
                                    enabled = !state.isApplying,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("launch_${game.edition.shortCode.lowercase()}"),
                                    shape = MaterialTheme.shapes.small,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = "Vao ${game.edition.shortCode}",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Launch,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onHealDisplayScale,
                    enabled = !state.isApplying,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("heal_display_scale_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DisplaySettings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sua Loi Man Hinh Phong To Cu (Reset wm)",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Vivo Y17s & Y36 Hardware Intelligence Blueprints
        item {
            NashSurfaceCard {
                SectionHeaderLabel(code = "03", title = "HO SO PHAN CUNG VIVO Y17S & Y36")
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.vivoProfiles, key = { it.id }) { profile ->
                        val selected = inspected?.id == profile.id
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onSelectProfile(profile) }
                                .testTag("profile_chip_${profile.id}"),
                            shape = MaterialTheme.shapes.small,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Text(
                                text = profile.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                if (inspected != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = inspected.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${inspected.socName} • ${inspected.gpuName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPill(
                            label = "MAN HINH",
                            value = "${inspected.nativeResolution} ${inspected.refreshRateHz}Hz",
                            modifier = Modifier.weight(1f)
                        )
                        MetricPill(
                            label = "SCALE DE XUAT",
                            value = "${(inspected.recommendedDownscale * 100).toInt()}% • ${inspected.recommendedFps} FPS",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Diem nghen: ${inspected.primaryBottleneck}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = inspected.tuningNotes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { onApplyProfilePreset(inspected) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("load_preset_button"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = "Nap Thong So Chuan Cho ${inspected.displayName}",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

private fun configFlag(runtimeState: GuardianRuntimeState): Boolean =
    runtimeState == GuardianRuntimeState.STANDBY_WATCHING

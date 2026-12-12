package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.GuardianRuntimeState
import com.example.nativebridge.NativeTelemetryBridge
import com.example.ui.NashUiState
import com.example.ui.components.MetricPill
import com.example.ui.components.MonochromeToggleRow
import com.example.ui.components.NashSurfaceCard
import com.example.ui.components.SectionHeaderLabel
import java.util.Locale

@Composable
fun GuardianSystemScreen(
    state: NashUiState,
    onToggleAutoActivate: (Boolean) -> Unit,
    onToggleAutoRestore: (Boolean) -> Unit,
    onToggleSmartThermal: (Boolean) -> Unit,
    onUpdateThermalLimit: (Float) -> Unit,
    onOpenUsageAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config = state.config
    val runtimeLabel = when (state.guardianRuntimeState) {
        GuardianRuntimeState.ACTIVE_SESSION -> "ACTIVE GUARD"
        GuardianRuntimeState.STANDBY_WATCHING -> "STANDBY WATCH"
        GuardianRuntimeState.IDLE -> "IDLE"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "GUARDIAN & SYSTEM",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "TU KICH HOAT KHI VAO GAME, BAO VE NHIET & NHAT KY",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Auto-Activate & Auto-Restore Safety Guard
        item {
            NashSurfaceCard(highlighted = config.autoActivateOnGameLaunch || config.autoRestoreOnExit) {
                SectionHeaderLabel(code = "01", title = "TU KICH HOAT & KHOI PHUC AN TOAN")
                Spacer(modifier = Modifier.height(8.dp))

                MonochromeToggleRow(
                    title = "Tu Kich Hoat Khi Vao Game (Watchdog)",
                    subtitle = "Khi ban mo Free Fire, FF MAX hoac FF VN, Guardian tu dong nap lam mo pixel, Game Driver va giam giat xoay ma khong can mo app truoc.",
                    checked = config.autoActivateOnGameLaunch,
                    onCheckedChange = onToggleAutoActivate,
                    testTag = "auto_activate_launch_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Tu Khoi Phuc Khi Thoat Free Fire",
                    subtitle = "Giam sat tien trinh dang mo va tra lai hoat anh, xoay man hinh, Game Driver goc ngay khi ban thoat game.",
                    checked = config.autoRestoreOnExit,
                    onCheckedChange = onToggleAutoRestore,
                    testTag = "auto_restore_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Bao Ve Nhiet Thong Minh",
                    subtitle = "Khong ep xung khi may am; Python danh gia toc do tang nhiet va tu ngat khi vuot nguong an toan.",
                    checked = config.smartThermalGuardEnabled,
                    onCheckedChange = onToggleSmartThermal,
                    testTag = "smart_thermal_switch"
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "NGUONG TU NGAT NHIET DO",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${String.format(Locale.US, "%.1f", config.thermalLimitCelsius)}°C",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Slider(
                    value = config.thermalLimitCelsius,
                    onValueChange = onUpdateThermalLimit,
                    valueRange = 40.0f..44.5f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("thermal_limit_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )

                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onOpenUsageAccess,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("usage_access_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = if (state.hasUsageStatsAccess) {
                            "Quyen Usage Access: DA CAP (San sang Watchdog)"
                        } else {
                            "Cap Quyen Usage Access (Ho tro tu kich hoat & thoat game)"
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Multi-language Engine Diagnostics
        item {
            NashSurfaceCard {
                SectionHeaderLabel(code = "02", title = "KIEN TRUC DA NGON NGU")
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPill(
                        label = "C++ NDK / JNI",
                        value = if (NativeTelemetryBridge.isNativeCppLoaded) "Loaded (.so)" else "ProcFS Active",
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = "PYTHON ENGINE",
                        value = state.analysis.engineSource,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPill(
                        label = "SHIZUKU AIDL",
                        value = state.shizukuState.name,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = "GUARDIAN",
                        value = runtimeLabel,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Day du an len GitHub de GitHub Actions tu dong chay kiem tra Python, bien dich C++ NDK + Chaquopy va xuat APK cai dat truc tiep.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Execution Logs
        item {
            SectionHeaderLabel(code = "03", title = "NHAT KY LENH SHIZUKU")
        }

        if (state.logs.isEmpty()) {
            item {
                NashSurfaceCard {
                    Text(
                        text = "Chua co lenh nao duoc thuc thi trong phien nay. Khi ban bam Kich Hoat hoac vao game qua Watchdog, toan bo lenh va ket qua that se hien thi tai day.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(state.logs) { log ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = log.timestampLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (log.success) "OK" else "ERR",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = log.command,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (log.output.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = log.output,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

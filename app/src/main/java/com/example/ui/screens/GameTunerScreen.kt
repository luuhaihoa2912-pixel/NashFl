package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.NashUiState
import com.example.ui.components.MinecraftPixelPreviewCanvas
import com.example.ui.components.MonochromeToggleRow
import com.example.ui.components.NashSurfaceCard
import com.example.ui.components.SectionHeaderLabel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun GameTunerScreen(
    state: NashUiState,
    onToggleGamePackage: (String) -> Unit,
    onUpdateDownscale: (Float) -> Unit,
    onToggleMinecraftBlur: (Boolean) -> Unit,
    onToggleForceGameDriver: (Boolean) -> Unit,
    onToggleSmoothRotation: (Boolean) -> Unit,
    onToggleLockLandscape: (Boolean) -> Unit,
    onToggleGameMode: (Boolean) -> Unit,
    onToggleBackgroundTrim: (Boolean) -> Unit,
    onSelectTargetFps: (Int) -> Unit,
    onVerifyLiveConfigs: () -> Unit,
    onApplyOptimization: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config = state.config

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "FREE FIRE LAB",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "LAM MO PIXEL CHI TRONG GAME, GAME DRIVER & CHONG DROP FPS",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Target Free Fire Editions (strictly 3 editions)
        item {
            NashSurfaceCard {
                SectionHeaderLabel(code = "01", title = "3 BAN FREE FIRE MUC TIEU")
                Spacer(modifier = Modifier.height(10.dp))
                state.installedGames.forEachIndexed { idx, game ->
                    val checked = game.edition.packageName in config.selectedPackages
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { onToggleGamePackage(game.edition.packageName) }
                            .padding(vertical = 6.dp)
                            .testTag("ff_target_${game.edition.shortCode.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = game.edition.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${game.edition.packageName}  •  " +
                                    if (game.isInstalled) "Da cai (${game.versionName ?: "OK"})" else "Chua cai tren may",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onToggleGamePackage(game.edition.packageName) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                                uncheckedColor = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                    if (idx < state.installedGames.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }

        // Pure Per-App Minecraft-style Pixel Downscaler
        item {
            NashSurfaceCard(highlighted = config.minecraftPixelBlurMode) {
                SectionHeaderLabel(code = "02", title = "LAM MO DO HOA KIEU MINECRAFT (CHI TRONG GAME)")
                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "CACH LY HOAN TOAN: Chi thu nho bo dem GPU ben trong game Free Fire da chon qua Game Overlay & Game Manager. Man hinh dien thoai ben ngoai giu nguyen 100%, khong phong to hay thu nho.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                MonochromeToggleRow(
                    title = "Che Do Do Hoa Khoi Pixel",
                    subtitle = "Ha do phan giai render rieng trong game xuong muc khoi vuong de giam tai GPU Adreno 610 va Mali-G52.",
                    checked = config.minecraftPixelBlurMode,
                    onCheckedChange = onToggleMinecraftBlur,
                    testTag = "minecraft_blur_switch"
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "TY LE RENDER TRONG GAME",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${(config.downscaleFactor * 100).roundToInt()}% (${String.format(Locale.US, "%.2f", config.downscaleFactor)}x)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Slider(
                    value = config.downscaleFactor,
                    onValueChange = onUpdateDownscale,
                    valueRange = 0.35f..1.0f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("downscale_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )

                val presets = listOf(
                    0.40f to "0.40x Khoi",
                    0.50f to "0.50x Mo",
                    0.65f to "0.65x Chuan",
                    0.75f to "0.75x Net",
                    1.00f to "1.00x Goc"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (value, label) ->
                        val active = kotlin.math.abs(config.downscaleFactor - value) < 0.04f
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clickable { onUpdateDownscale(value) }
                                .testTag("preset_${(value * 100).roundToInt()}"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                MinecraftPixelPreviewCanvas(
                    downscaleFactor = config.downscaleFactor,
                    effectiveSize = state.analysis.effectiveRenderSize,
                    gpuSavingsPercent = state.analysis.gpuFillSavingsPercent
                )

                if (state.liveGameOverlayStatuses.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "TRANG THAI PER-APP THUC TE TU HE THONG",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    state.liveGameOverlayStatuses.forEach { live ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = live.edition.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${live.downscaleLabel} • ${if (live.driverOptedIn) "GameDriver ON" else "Default"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onVerifyLiveConfigs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("verify_game_overlay_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = "Kiem Tra Trang Thai Game Overlay & Driver",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Game Driver, Rotation, Frame Pacing & Memory Controls
        item {
            NashSurfaceCard {
                SectionHeaderLabel(code = "03", title = "GAME DRIVER, XOAY MAN HINH & FPS")
                Spacer(modifier = Modifier.height(8.dp))

                MonochromeToggleRow(
                    title = "Ep Android Game Driver (Rieng Cho Game)",
                    subtitle = "Dang ky cac goi Free Fire vao Production Game Driver giup bien dich shader muot hon (${state.analysis.driverPolicyCode}).",
                    checked = config.forceGameDriverEnabled,
                    onCheckedChange = onToggleForceGameDriver,
                    testTag = "force_game_driver_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Giam Nang Khi Xoay Ngang / Doc",
                    subtitle = "Giam hoat anh SurfaceFlinger trong luc choi (tu khoi phuc 1.0x ngay khi thoat game).",
                    checked = config.smoothRotationEnabled,
                    onCheckedChange = onToggleSmoothRotation,
                    testTag = "smooth_rotation_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Khoa Xoay Ngang Trong Tran",
                    subtitle = "Tat cam bien xoay tu dong khi dang vao tran de tranh giat khung hinh.",
                    checked = config.lockLandscapeRotation,
                    onCheckedChange = onToggleLockLandscape,
                    testTag = "lock_landscape_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Android Game Mode: Custom / Performance",
                    subtitle = "Uu tien bo dinh tuyen GameManager va backbuffer downscale cho 3 ban Free Fire.",
                    checked = config.gameModePerformanceEnabled,
                    onCheckedChange = onToggleGameMode,
                    testTag = "game_mode_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Don RAM Nen Thong Minh",
                    subtitle = "Giai phong bo nho dem de han che zRAM swap tren Vivo Y17s 4GB/6GB.",
                    checked = config.backgroundTrimEnabled,
                    onCheckedChange = onToggleBackgroundTrim,
                    testTag = "background_trim_switch"
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "MUC FPS MUC TIEU",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(60, 90).forEach { fps ->
                        val selected = config.targetFps == fps
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clickable { onSelectTargetFps(fps) }
                                .testTag("fps_chip_$fps"),
                            shape = MaterialTheme.shapes.small,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "$fps FPS STABLE",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onApplyOptimization,
                enabled = !state.isApplying,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("tuner_apply_button"),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "Ap Dung Cau Hinh Chi Trong Free Fire",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

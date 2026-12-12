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
import kotlin.math.roundToInt

@Composable
fun GameTunerScreen(
    state: NashUiState,
    onToggleGamePackage: (String) -> Unit,
    onUpdateDownscale: (Float) -> Unit,
    onToggleMinecraftBlur: (Boolean) -> Unit,
    onToggleForceWmSize: (Boolean) -> Unit,
    onToggleSmoothRotation: (Boolean) -> Unit,
    onToggleLockLandscape: (Boolean) -> Unit,
    onToggleGameMode: (Boolean) -> Unit,
    onToggleBackgroundTrim: (Boolean) -> Unit,
    onSelectTargetFps: (Int) -> Unit,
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
                    text = "TOI UU DO HOA PIXEL, XOAY MAN HINH & CHONG DROP FPS",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Target Free Fire Editions
        item {
            NashSurfaceCard {
                SectionHeaderLabel(code = "01", title = "PHIEN BAN FREE FIRE MUC TIEU")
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
                                text = "${game.edition.packageName} • " +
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

        // Minecraft-style Pixel Downscaler
        item {
            NashSurfaceCard(highlighted = config.minecraftPixelBlurMode) {
                SectionHeaderLabel(code = "02", title = "LAM MO DO HOA KIEU MINECRAFT")
                Spacer(modifier = Modifier.height(8.dp))
                MonochromeToggleRow(
                    title = "Che Do Do Hoa Khoi Pixel",
                    subtitle = "Ha do phan giai render GPU xuong muc khoi vuong de giam tai Adreno 610 va Mali-G52 khi giao tranh.",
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
                        text = "TY LE RENDER GAME",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${(config.downscaleFactor * 100).roundToInt()}% (${String.format("%.2f", config.downscaleFactor)}x)",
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
                Spacer(modifier = Modifier.height(8.dp))
                MonochromeToggleRow(
                    title = "Cuong Buc wm size Bo Sung",
                    subtitle = "Dung khi Funtouch OS 13 bo qua game_overlay; tu dong reset khi thoat game.",
                    checked = config.forceWmSizeFallback,
                    onCheckedChange = onToggleForceWmSize,
                    testTag = "force_wmsize_switch"
                )
            }
        }

        // Rotation, Frame Pacing & Memory Controls
        item {
            NashSurfaceCard {
                SectionHeaderLabel(code = "03", title = "XOAY MAN HINH & ON DINH FPS")
                Spacer(modifier = Modifier.height(8.dp))

                MonochromeToggleRow(
                    title = "Giam Nang Khi Xoay Ngang / Doc",
                    subtitle = "Cat giam hoat anh SurfaceFlinger (0.25x) giup chuyen huong camera va xoay man hinh tuc thi.",
                    checked = config.smoothRotationEnabled,
                    onCheckedChange = onToggleSmoothRotation,
                    testTag = "smooth_rotation_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Khoa Xoay Ngang Trong Tran",
                    subtitle = "Tat cam bien xoay tu dong de tranh giat khung hinh khi cam may nghieng.",
                    checked = config.lockLandscapeRotation,
                    onCheckedChange = onToggleLockLandscape,
                    testTag = "lock_landscape_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                MonochromeToggleRow(
                    title = "Android Game Mode: Performance",
                    subtitle = "Uu tien bo dinh tuyen GameManager cho goi Free Fire da chon.",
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
                    text = "Ap Dung Cau Hinh Free Fire Ngay",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

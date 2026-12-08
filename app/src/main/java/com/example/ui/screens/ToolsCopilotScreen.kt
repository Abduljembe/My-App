package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.firebase.signOutUser
import com.example.ui.components.CockpitCard
import com.example.ui.components.NestedWell
import com.example.ui.components.SectionTitle
import com.example.ui.components.TabularText
import com.example.ui.components.rememberSafeTts
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.CockpitCanvas
import com.example.ui.theme.CockpitDeepWell
import com.example.ui.theme.ElectricTeal
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.AiCopilotViewModel
import com.example.viewmodel.AiTaskState
import com.example.viewmodel.CockpitViewModel
import com.example.viewmodel.DataUiState

@Composable
fun ToolsCopilotScreen(
    viewModel: CockpitViewModel,
    aiViewModel: AiCopilotViewModel,
    onSignedOut: () -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0 = Jarvis Copilot, 1 = Chart Analyzer, 2 = Settings & Vault

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitCanvas)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Jarvis Copilot", "Chart Vision", "Vault & Sync").forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label) },
                    modifier = Modifier.testTag("tools_subtab_$idx"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricTeal.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricTeal
                    )
                )
            }
        }

        when (subTab) {
            0 -> JarvisCopilotTab(viewModel, aiViewModel)
            1 -> ChartScreenshotTab(viewModel, aiViewModel)
            else -> SettingsVaultTab(viewModel, onSignedOut)
        }
    }
}

@Composable
private fun JarvisCopilotTab(
    viewModel: CockpitViewModel,
    aiViewModel: AiCopilotViewModel
) {
    val chatHistory by aiViewModel.chatHistory.collectAsStateWithLifecycle()
    val copilotState by aiViewModel.copilotState.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val selectedPair by viewModel.selectedPair.collectAsStateWithLifecycle()

    var input by remember { mutableStateOf("") }
    val tts = rememberSafeTts()

    val contextSnapshot = "Net Worth: KES ${metrics.netWorth.toInt()}, Safe-to-Spend Today: KES ${metrics.dailySafeToSpend.toInt()}, " +
        "Open Trades: ${metrics.openPositionsCount}, Floating PnL: USD ${metrics.floatingPnlUsd.toInt()}, Active Pair: $selectedPair"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (chatHistory.isEmpty() && copilotState is AiTaskState.Idle) {
                item {
                    CockpitCard(borderColor = ElectricTeal.copy(alpha = 0.4f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = ElectricTeal)
                            Spacer(Modifier.width(8.dp))
                            Text("Jarvis · Mullah Copilot", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ask about your Kenya cashflow, KRA PAYE tax planning, MMF vs SACCO allocation, or XAU/USD & FX setups.",
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                aiViewModel.sendCopilotMessage(
                                    "Give me a concise action plan to boost my Kenya emergency runway and optimize my trading risk today.",
                                    contextSnapshot
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Run Daily Wealth & Risk Check")
                        }
                    }
                }
            }

            itemsIndexed(chatHistory, key = { idx, _ -> "chat_$idx" }) { idx, turn ->
                CockpitCard(
                    borderColor = if (turn.isUser) InfoCyan.copy(alpha = 0.4f) else ElectricTeal.copy(alpha = 0.4f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (turn.isUser) "You" else "Jarvis",
                            fontWeight = FontWeight.Bold,
                            color = if (turn.isUser) InfoCyan else ElectricTeal
                        )
                        if (!turn.isUser && tts.isReady) {
                            IconButton(onClick = {
                                tts.speak(turn.text, "jarvis_reply_$idx")
                            }) {
                                Icon(Icons.Filled.RecordVoiceOver, contentDescription = "Read reply aloud", tint = ElectricTeal, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Text(turn.text, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                }
            }

            when (val st = copilotState) {
                is AiTaskState.Loading -> item {
                    NestedWell {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = ElectricTeal, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Jarvis is analyzing…", color = TextSecondary)
                        }
                    }
                }
                is AiTaskState.Streaming -> item {
                    CockpitCard(borderColor = ElectricTeal.copy(alpha = 0.5f)) {
                        Text("Jarvis (streaming…)", fontWeight = FontWeight.Bold, color = ElectricTeal)
                        Text(st.partialText, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is AiTaskState.Error -> item {
                    NestedWell {
                        Text(st.message, color = BearishRed, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                else -> {}
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ask Jarvis about KES, M-Pesa, or setups…") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("jarvis_chat_input")
            )
            Button(
                onClick = {
                    val prompt = input
                    input = ""
                    aiViewModel.sendCopilotMessage(prompt, contextSnapshot)
                },
                enabled = copilotState !is AiTaskState.Loading && copilotState !is AiTaskState.Streaming,
                modifier = Modifier.height(54.dp).testTag("jarvis_send_button"),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send to Jarvis")
            }
        }
    }
}

@Composable
private fun ChartScreenshotTab(
    viewModel: CockpitViewModel,
    aiViewModel: AiCopilotViewModel
) {
    val context = LocalContext.current
    val selectedPair by viewModel.selectedPair.collectAsStateWithLifecycle()
    val screenshotState by aiViewModel.screenshotState.collectAsStateWithLifecycle()
    var pickedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired = true
                        val maxDim = maxOf(info.size.width, info.size.height)
                        if (maxDim > 1280) {
                            decoder.setTargetSampleSize((maxDim / 1280).coerceAtLeast(1))
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
            }.onSuccess { bitmap ->
                pickedBitmap = bitmap
                aiViewModel.analyzeChartScreenshot(bitmap, selectedPair)
            }.onFailure { err ->
                aiViewModel.reportScreenshotError(
                    err.localizedMessage ?: "Unable to decode selected chart image."
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitCard {
                SectionTitle(
                    title = "Chart Screenshot Analyzer",
                    subtitle = "Uses zero-permission Photo Picker + Gemini Multimodal Vision"
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pick_chart_screenshot_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricTeal, contentColor = CockpitDeepWell)
                ) {
                    Icon(Icons.Filled.ImageSearch, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Pick Chart Screenshot", fontWeight = FontWeight.Bold)
                }
            }
        }

        pickedBitmap?.let { bmp ->
            item {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Selected trading chart screenshot",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }
        }

        when (val st = screenshotState) {
            is AiTaskState.Loading -> item {
                CockpitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = ElectricTeal, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Inspecting Order Blocks, FVG & market structure…", color = TextSecondary)
                    }
                }
            }
            is AiTaskState.Streaming -> item {
                CockpitCard(borderColor = InfoCyan.copy(alpha = 0.5f)) {
                    Text("Chart Vision Markup", fontWeight = FontWeight.Bold, color = InfoCyan)
                    Spacer(Modifier.height(4.dp))
                    Text(st.partialText, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            is AiTaskState.Success -> item {
                CockpitCard(borderColor = BullishGreen.copy(alpha = 0.5f)) {
                    Text("Verified Chart Analysis", fontWeight = FontWeight.Bold, color = BullishGreen)
                    Spacer(Modifier.height(6.dp))
                    Text(st.data, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            is AiTaskState.Error -> item {
                NestedWell {
                    Text(st.message, color = BearishRed)
                }
            }
            else -> {}
        }
    }
}

@Composable
private fun SettingsVaultTab(
    viewModel: CockpitViewModel,
    onSignedOut: () -> Unit
) {
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val localPrefs by viewModel.localPrefs.collectAsStateWithLifecycle()
    val profile = (profileState as? DataUiState.Success)?.data

    var bridgeEnabled by remember(profile?.bridgeEnabled) { mutableStateOf(profile?.bridgeEnabled ?: true) }
    var bridgePct by remember(profile?.bridgePct) { mutableFloatStateOf((profile?.bridgePct ?: 25.0).toFloat()) }
    var backendUrlInput by remember(localPrefs.customBackendUrl) { mutableStateOf(localPrefs.customBackendUrl) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { runCatching { CredentialManager.create(context) }.getOrNull() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CockpitCard {
                SectionTitle("Wealth Profit Bridge", subtitle = "Route closed trading profits into Emergency Fund & Goals")
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-Route Profits", color = TextPrimary)
                    Switch(
                        checked = bridgeEnabled,
                        onCheckedChange = {
                            bridgeEnabled = it
                            viewModel.updateProfitBridge(it, bridgePct.toDouble())
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = CockpitDeepWell, checkedTrackColor = BullishGreen)
                    )
                }
                TabularText("Allocation: ${bridgePct.toInt()}%", color = ElectricTeal)
                Slider(
                    value = bridgePct,
                    onValueChange = { bridgePct = it },
                    onValueChangeFinished = { viewModel.updateProfitBridge(bridgeEnabled, bridgePct.toDouble()) },
                    valueRange = 5f..80f,
                    colors = SliderDefaults.colors(thumbColor = ElectricTeal, activeTrackColor = ElectricTeal)
                )
            }
        }

        item {
            CockpitCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = InfoCyan)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Biometric Vault Lock", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("Require fingerprint/device lock on app resume", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    Switch(
                        checked = localPrefs.biometricLockEnabled,
                        onCheckedChange = { viewModel.setBiometricLock(it) },
                        modifier = Modifier.testTag("biometric_lock_switch")
                    )
                }
            }
        }

        item {
            CockpitCard {
                SectionTitle("Optional Express Backend Bridge", subtitle = "Connect to your deployed MY app Express server URL")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = backendUrlInput,
                    onValueChange = { backendUrlInput = it },
                    placeholder = { Text("https://your-myapp-server.run.app") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.saveCustomBackendUrl(backendUrlInput) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Server Endpoint")
                }
            }
        }

        item {
            CockpitCard {
                Text("Signed in as ${profile?.displayName ?: "Member"}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(profile?.email.orEmpty(), color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        signOutUser(credentialManager, scope, onSignOutComplete = onSignedOut)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = BearishRed)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sign_out_label), color = BearishRed, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

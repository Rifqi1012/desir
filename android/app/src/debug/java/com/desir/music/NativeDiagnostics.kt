package com.desir.music

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.desir.music.design.LocalDesirColors
import com.desir.music.nativecore.CoreInfo
import com.desir.music.nativecore.NativeCore
import com.desir.music.nativecore.NativeCoreException
import com.desir.music.ui.components.GlassButton
import com.desir.music.ui.components.GlassCard
import com.desir.music.ui.components.SectionHeader

private sealed interface DiagnosticsState {
    data object Loading : DiagnosticsState
    data class Ready(val info: CoreInfo, val sync: UInt, val async: UInt) : DiagnosticsState
    data class Failed(val message: String) : DiagnosticsState
}

@Composable
internal fun NativeDiagnostics() {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val colors = LocalDesirColors.current
    var state by remember { mutableStateOf<DiagnosticsState>(DiagnosticsState.Loading) }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            state = DiagnosticsState.Loading
            state = try {
                NativeCore.withSession {
                    DiagnosticsState.Ready(info(), demoBasisPoints(37), demoAsync(42, 150u))
                }
            } catch (error: NativeCoreException) {
                DiagnosticsState.Failed(error.message.orEmpty())
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SectionHeader(
            title = stringResource(R.string.native_diagnostics_title),
            subtitle = "Debug build only · excluded from release APKs",
        )
        GlassCard(contentPadding = PaddingValues(16.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (val result = state) {
                    DiagnosticsState.Loading -> Text(
                        text = stringResource(R.string.native_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                    is DiagnosticsState.Failed -> Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                    is DiagnosticsState.Ready -> {
                        Text(
                            text = stringResource(
                                R.string.native_core_ready,
                                result.info.version,
                                result.info.bridgeRevision.toLong(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.native_demo_sync, result.sync.toLong()),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceMuted,
                        )
                        Text(
                            text = stringResource(R.string.native_demo_async, result.async.toLong()),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceMuted,
                        )
                    }
                }
                GlassButton(
                    text = stringResource(R.string.provider_diagnostics_title),
                    onClick = {
                        context.startActivity(Intent(context, ProviderDiagnosticsActivity::class.java))
                    },
                )
            }
        }
    }
}

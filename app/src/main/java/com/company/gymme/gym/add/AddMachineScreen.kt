package com.company.gymme.gym.add

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import kotlinx.coroutines.launch
import java.io.File

/**
 * The add/edit machine screen. Stateless: renders [state] and calls the view model through the callbacks.
 * [onCameraDenied] is called when the camera permission is refused (the step then offers gallery plus manual/skip); [onCameraError] reports a failed capture or an unusable camera.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMachineScreen(
    state: AddMachineUiState,
    onCaptured: (File) -> Unit,
    onPhotoPicked: (Uri) -> Unit,
    captureTarget: () -> File,
    onRetake: () -> Unit,
    onUsePhoto: () -> Unit,
    onAddSticker: () -> Unit,
    onSkipSticker: () -> Unit,
    onRetry: () -> Unit,
    onChooseManually: () -> Unit,
    onCameraDenied: () -> Unit,
    onCameraError: (unusable: Boolean) -> Unit,
    onName: (String) -> Unit,
    onToggle: (String) -> Unit,
    onToggleOthers: () -> Unit,
    onOpenExercise: (String) -> Unit,
    onConfirm: () -> Unit,
    onErrorShown: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The system photo picker needs no storage permission; a cancelled pick (null) does nothing.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPhotoPicked(uri)
    }
    val pickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val snackbar = remember { SnackbarHostState() }
    // Clearing the error changes the effect key; the snackbar must outlive that, so it runs in its own scope.
    val scope = rememberCoroutineScope()
    val photoFailed = stringResource(R.string.add_machine_photo_failed)
    val saveFailed = stringResource(R.string.add_machine_save_failed)
    LaunchedEffect(state.error) {
        val message = when (state.error) {
            AddMachineError.PHOTO_FAILED -> photoFailed
            AddMachineError.SAVE_FAILED -> saveFailed
            null -> return@LaunchedEffect
        }
        onErrorShown()
        scope.launch { snackbar.showSnackbar(message) }
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.editing) R.string.edit_machine_title else R.string.add_machine_title))
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.step) {
                AddStep.CAMERA, AddStep.CAMERA_STICKER -> {
                    val sticker = state.step == AddStep.CAMERA_STICKER
                    if (state.cameraUnavailable) {
                        StepColumn {
                            Text(
                                stringResource(
                                    if (sticker) R.string.add_machine_sticker_camera_denied else R.string.add_machine_camera_denied,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                            )
                            WideButton(R.string.add_machine_choose_gallery, pickPhoto)
                            if (sticker) {
                                WideOutlinedButton(R.string.add_machine_sticker_skip, onSkipSticker)
                            } else {
                                WideOutlinedButton(R.string.add_machine_choose_manually, onChooseManually)
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            CameraCapture(
                                target = captureTarget,
                                onCaptured = onCaptured,
                                onDenied = onCameraDenied,
                                onError = onCameraError,
                                hint = stringResource(
                                    if (sticker) R.string.add_machine_sticker_hint else R.string.add_machine_camera_hint,
                                ),
                            )
                            // Above the 72dp shutter (32dp from the bottom), clear of the hint at the top.
                            OutlinedButton(
                                onClick = pickPhoto,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                ),
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp, start = 24.dp, end = 24.dp)
                                    .heightIn(min = 52.dp),
                            ) { Text(stringResource(R.string.add_machine_choose_gallery)) }
                        }
                    }
                }
                AddStep.REVIEW_PHOTO -> ReviewPhoto(state.photoPath, state.photoUrl, onUsePhoto, onRetake)
                AddStep.REVIEW_STICKER -> ReviewPhoto(state.stickerPath, null, onUsePhoto, onRetake)
                AddStep.ASK_STICKER -> StepColumn {
                    Text(
                        stringResource(R.string.add_machine_sticker_q),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(R.string.add_machine_sticker_why),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    WideButton(R.string.add_machine_sticker_take, onAddSticker)
                    WideOutlinedButton(R.string.add_machine_sticker_skip, onSkipSticker)
                }
                AddStep.IDENTIFYING -> StepColumn {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.add_machine_identifying), style = MaterialTheme.typography.titleMedium)
                }
                AddStep.FAILED -> StepColumn {
                    Text(
                        stringResource(R.string.add_machine_failed_title),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(failedMessage(state.failure)),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    WideButton(R.string.add_machine_try_again, onRetry)
                    WideOutlinedButton(R.string.add_machine_choose_manually, onChooseManually)
                    if (showRetakePhoto(state)) WideOutlinedButton(R.string.add_machine_retake_photo, onRetake)
                }
                AddStep.CONFIRM -> MachineConfirmContent(
                    state = state,
                    onName = onName,
                    onToggle = onToggle,
                    onToggleOthers = onToggleOthers,
                    onOpenExercise = onOpenExercise,
                    onRetakePhoto = onRetake,
                    onConfirm = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun ReviewPhoto(path: String?, url: String?, onUse: () -> Unit, onRetake: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MachinePhoto(
            path = path,
            url = url,
            modifier = Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.medium),
        )
        WideButton(R.string.add_machine_use_photo, onUse)
        WideOutlinedButton(R.string.add_machine_retake, onRetake)
    }
}

@Composable
private fun StepColumn(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = maxHeight).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content() }
    }
}

@Composable
private fun WideButton(textRes: Int, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(textRes)) }
}

@Composable
private fun WideOutlinedButton(textRes: Int, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(stringResource(textRes))
    }
}

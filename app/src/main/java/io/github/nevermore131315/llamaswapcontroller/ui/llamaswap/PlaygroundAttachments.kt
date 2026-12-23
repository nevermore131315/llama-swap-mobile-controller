package io.github.nevermore131315.llamaswapcontroller.ui.llamaswap

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nevermore131315.llamaswapcontroller.R
import io.github.nevermore131315.llamaswapcontroller.data.llamaswap.LlamaSwapChatImage
import io.github.nevermore131315.llamaswapcontroller.data.llamaswap.PlaygroundImages
import io.github.nevermore131315.llamaswapcontroller.theme.LocalSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The composer's + button. Photos come from the system picker and the camera app, which hand over
 * only what the user chose, so the app needs no storage or camera permission.
 */
@Composable
internal fun AttachMenu(onAttach: (List<suspend () -> LlamaSwapChatImage>) -> Unit) {
    val context = LocalContext.current.applicationContext
    var expanded by remember { mutableStateOf(false) }
    // Survives the app being recreated behind the camera.
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val picker =
        rememberLauncherForActivityResult(PickMultipleVisualMedia(PlaygroundImages.MAX_PER_MESSAGE)) { uris ->
            if (uris.isNotEmpty()) {
                onAttach(uris.map { uri -> suspend { PlaygroundImages.load(context.contentResolver, uri) } })
            }
        }
    val camera =
        rememberLauncherForActivityResult(TakePicture()) { taken ->
            val uri = cameraUri
            cameraUri = null
            if (taken && uri != null) {
                onAttach(
                    listOf(
                        suspend {
                            try {
                                PlaygroundImages.load(context.contentResolver, uri)
                            } finally {
                                context.contentResolver.delete(uri, null, null)
                            }
                        },
                    ),
                )
            }
        }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.llamaswap_playground_attach))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.llamaswap_playground_attach_photos)) },
                leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                onClick = {
                    expanded = false
                    picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.llamaswap_playground_attach_camera)) },
                leadingIcon = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                onClick = {
                    expanded = false
                    val uri = PlaygroundImages.newCameraUri(context)
                    cameraUri = uri
                    try {
                        camera.launch(uri)
                    } catch (_: ActivityNotFoundException) {
                        // No camera app: nothing to attach.
                        cameraUri = null
                    }
                },
            )
        }
    }
}

/** Anything the user should know before sending. */
@Composable
internal fun PlaygroundNotes(state: PlaygroundUiState) {
    val spacing = LocalSpacing.current
    val notes =
        buildList {
            when (state.imageError) {
                PlaygroundImageError.UNREADABLE -> {
                    add(stringResource(R.string.llamaswap_playground_image_unreadable))
                }

                PlaygroundImageError.TOO_MANY -> {
                    add(stringResource(R.string.llamaswap_playground_image_limit, PlaygroundImages.MAX_PER_MESSAGE))
                }

                null -> {}
            }
            if (state.imagesUnsupported) {
                val name = state.selectedModel?.displayName.orEmpty()
                add(stringResource(R.string.llamaswap_playground_text_only, name))
            }
            if (state.params.hasInvalid) add(stringResource(R.string.llamaswap_playground_params_invalid))
        }
    Column(modifier = Modifier.padding(horizontal = spacing.md)) {
        notes.forEach {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun DraftImages(
    images: List<LlamaSwapChatImage>,
    loading: Int,
    onRemove: (LlamaSwapChatImage) -> Unit,
) {
    val spacing = LocalSpacing.current
    Row(
        modifier =
            Modifier
                .horizontalScroll(
                    rememberScrollState(),
                ).padding(horizontal = spacing.sm, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        images.forEach { image ->
            Box {
                Thumbnail(image, 72.dp)
                FilledTonalIconButton(
                    onClick = { onRemove(image) },
                    modifier = Modifier.align(Alignment.TopEnd).size(28.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.llamaswap_playground_image_remove),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        repeat(loading) {
            Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
internal fun SentImages(images: List<LlamaSwapChatImage>) {
    val spacing = LocalSpacing.current
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        images.forEach { Thumbnail(it, if (images.size == 1) 240.dp else 120.dp, crop = false) }
    }
}

@Composable
private fun Thumbnail(
    image: LlamaSwapChatImage,
    side: Dp,
    crop: Boolean = true,
) {
    val sidePx = with(androidx.compose.ui.platform.LocalDensity.current) { side.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(null, image, sidePx) {
        value = withContext(Dispatchers.Default) { PlaygroundImages.thumbnail(image, sidePx)?.asImageBitmap() }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        // Uncropped, the picture decides its own shape once it is decoded.
        modifier =
            if (crop ||
                bitmap == null
            ) {
                Modifier.size(side)
            } else {
                Modifier.sizeIn(maxWidth = side, maxHeight = side)
            },
    ) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = stringResource(R.string.llamaswap_playground_image),
                contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            )
        }
    }
}

package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.util.StorageManager
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightTeal
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Offline picker dialog for embedding diagrams, graphs, and photos directly inside
 * StudyVault typed questions/answers. Immediately copies picked/captured media into
 * private `filesDir/embedded_media/` so original gallery deletion never breaks saved notes.
 */
@Composable
fun EmbeddedPicturePickerDialog(
    onPictureCopied: (fileName: String, caption: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var cameraPermissionDenied by remember { mutableStateOf(false) }
    var copiedFileName by remember { mutableStateOf<String?>(null) }
    var captionText by remember { mutableStateOf("") }
    var isCopying by remember { mutableStateOf(false) }

    fun handleIncomingImageUri(uri: Uri) {
        if (isCopying) return
        isCopying = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                StorageManager.copyImageUriToEmbeddedMedia(context, uri)
            }
            isCopying = false
            res.onSuccess { storedFile ->
                copiedFileName = storedFile.name
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.localizedMessage ?: "Could not load selected picture.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            cameraPermissionDenied = false
            handleIncomingImageUri(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists() && file.length() > 0L) {
            handleIncomingImageUri(Uri.fromFile(file))
        } else {
            runCatching { file?.delete() }
        }
    }

    fun launchCameraNow() {
        runCatching {
            val camDir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
            val tempFile = File(camDir, "diagram_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = tempFile
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                tempFile
            )
            takePictureLauncher.launch(uri)
        }.onFailure {
            Toast.makeText(context, "Unable to open camera on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPermissionDenied = false
            launchCameraNow()
        } else {
            cameraPermissionDenied = true
        }
    }

    fun requestOrOpenCamera() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            cameraPermissionDenied = false
            launchCameraNow()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun openGalleryPicker() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    if (copiedFileName != null) {
        val readyName = copiedFileName!!
        AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(AppIcons.AddPhoto, contentDescription = null, tint = DeepTeal) },
            title = { Text("Insert diagram or picture", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "This image is saved inside StudyVault so it will stay safe even if you delete the original from your gallery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = captionText,
                        onValueChange = { if (it.length <= 120) captionText = it },
                        label = { Text("Caption (optional)") },
                        placeholder = { Text("e.g. Circuit diagram") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("embedded_picture_caption_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPictureCopied(readyName, captionText.trim().ifBlank { null })
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("embedded_picture_confirm_insert")
                ) {
                    Text("Insert", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    } else {
        AlertDialog(
            onDismissRequest = { if (!isCopying) onDismiss() },
            title = { Text("Insert picture or diagram", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (cameraPermissionDenied) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WarmAmber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Camera permission is off. You can allow it in Settings or choose a photo from your gallery instead.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                        data = Uri.fromParts("package", context.packageName, null)
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Open settings", fontWeight = FontWeight.Bold, color = DeepTeal)
                                    }
                                    TextButton(
                                        onClick = { openGalleryPicker() },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Choose from gallery", fontWeight = FontWeight.SemiBold, color = DeepTeal)
                                    }
                                }
                            }
                        }
                    }

                    PictureSourceOptionCard(
                        title = "Choose from gallery",
                        subtitle = "Pick a diagram, graph, or screenshot",
                        icon = AppIcons.Image,
                        enabled = !isCopying,
                        testTag = "embedded_picture_pick_gallery",
                        onClick = { openGalleryPicker() }
                    )

                    PictureSourceOptionCard(
                        title = "Take a photo",
                        subtitle = "Snap a hand-drawn sketch or figure",
                        icon = AppIcons.Camera,
                        enabled = !isCopying,
                        testTag = "embedded_picture_take_photo",
                        onClick = { requestOrOpenCamera() }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(
                    onClick = { if (!isCopying) onDismiss() },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@Composable
private fun PictureSourceOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = LightTeal,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

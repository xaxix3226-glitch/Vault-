package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NoPhotography
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import java.io.File

@Composable
fun ImportSourceSelectorDialog(
    slotTitle: String = "Paper Document",
    onDismiss: () -> Unit,
    onDocumentsSelected: (List<Uri>) -> Unit,
    onQuickAddSelected: () -> Unit
) {
    val context = LocalContext.current

    var showCameraDeniedDialog by remember { mutableStateOf(false) }
    var showCameraBatchDialog by remember { mutableStateOf(false) }
    val capturedCameraUris = remember { mutableStateListOf<Uri>() }

    // PDF File Picker
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onDocumentsSelected(listOf(uri))
            onDismiss()
        }
    }

    // Multi-Image Gallery Picker (Zero-permission system Photo Picker)
    val multiImagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onDocumentsSelected(uris)
            onDismiss()
        }
    }

    // Screenshot Picker
    val screenshotPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onDocumentsSelected(uris)
            onDismiss()
        }
    }

    // Camera launcher
    var tempCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && tempCameraUri != null) {
            capturedCameraUris.add(tempCameraUri!!)
            showCameraBatchDialog = true
        }
    }

    fun launchCameraInternal() {
        try {
            val cacheDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
            val photoFile = File(cacheDir, "study_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                photoFile
            )
            tempCameraUri = uri
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchCameraInternal()
        } else {
            showCameraDeniedDialog = true
        }
    }

    fun startCameraFlow() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            launchCameraInternal()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Batch camera review dialog
    if (showCameraBatchDialog) {
        CameraBatchDialog(
            capturedUris = capturedCameraUris,
            onAddAnotherPage = {
                showCameraBatchDialog = false
                launchCameraInternal()
            },
            onDone = { uris ->
                showCameraBatchDialog = false
                onDocumentsSelected(uris)
                onDismiss()
            },
            onCancel = {
                showCameraBatchDialog = false
                if (capturedCameraUris.isNotEmpty()) {
                    onDocumentsSelected(capturedCameraUris.toList())
                    onDismiss()
                }
            }
        )
    }

    // Camera Denied Dialog
    if (showCameraDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showCameraDeniedDialog = false },
            icon = { Icon(Icons.Default.NoPhotography, contentDescription = null, tint = DangerRed) },
            title = { Text("Camera Permission Required") },
            text = {
                Text(
                    text = "StudyVault needs camera access to capture physical exam questions and solution memos. You can grant camera permission in system settings or choose images from your gallery instead.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCameraDeniedDialog = false
                        multiImagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Pick from Gallery")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCameraDeniedDialog = false }) {
                    Text("Close")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Import $slotTitle",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Choose source for questions or memo solutions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("import_sources_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ImportSourceOption(
                    title = "PDF File",
                    subtitle = "Past papers, exam worksheets, memos",
                    icon = Icons.Default.Description,
                    iconTint = DeepTeal,
                    onClick = {
                        pdfPickerLauncher.launch(arrayOf("application/pdf"))
                    },
                    testTag = "source_pdf"
                )

                ImportSourceOption(
                    title = "Multi-Image Document (Gallery)",
                    subtitle = "Select multiple photos as pages of one document",
                    icon = Icons.Default.Collections,
                    iconTint = Color(0xFF7C3AED),
                    onClick = {
                        multiImagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    testTag = "source_gallery"
                )

                ImportSourceOption(
                    title = "Camera (Batch Mode)",
                    subtitle = "Snap multiple printed textbook or test pages",
                    icon = Icons.Default.CameraAlt,
                    iconTint = Color(0xFF2563EB),
                    onClick = {
                        capturedCameraUris.clear()
                        startCameraFlow()
                    },
                    testTag = "source_camera"
                )

                ImportSourceOption(
                    title = "Screenshot",
                    subtitle = "Crop digital problems & auto-trim status bars",
                    icon = Icons.Default.Screenshot,
                    iconTint = WarmAmber,
                    onClick = {
                        screenshotPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    testTag = "source_screenshot"
                )

                ImportSourceOption(
                    title = "Quick Add from Gallery",
                    subtitle = "Directly pick question & answer images without cropping",
                    icon = Icons.Default.Image,
                    iconTint = Color(0xFF059669),
                    onClick = {
                        onDismiss()
                        onQuickAddSelected()
                    },
                    testTag = "source_quick_add"
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_import_source_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
private fun ImportSourceOption(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(10.dp),
                color = iconTint.copy(alpha = 0.12f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

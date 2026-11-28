package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NoPhotography
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.data.util.ImportCacheManager
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import java.io.File

private enum class ImportSourceStep {
    MAIN_CHOICE,
    IMAGES_SUBCHOICE
}

@Composable
fun ImportSourceSelectorDialog(
    slotTitle: String = "Document",
    onDismiss: () -> Unit,
    onDocumentsSelected: (uris: List<Uri>, isPdf: Boolean) -> Unit,
    onTypeOrPaste: (() -> Unit)? = null,
    typeOrPasteSubtitle: String = "Type or paste exam text & maths",
    onImportError: (String) -> Unit = {}
) {
    val context = LocalContext.current

    var currentStep by rememberSaveable { mutableStateOf(ImportSourceStep.MAIN_CHOICE) }
    var showCameraDeniedDialog by remember { mutableStateOf(false) }
    var tempCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }

    // 1. PDF File Picker
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onDocumentsSelected(listOf(uri), true)
        }
    }

    // 2. Gallery Multi-Image Picker (system Photo Picker, supports screenshots & photos)
    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onDocumentsSelected(uris, false)
        }
    }

    // 3. Camera Single Photo Capture (writes directly into cache)
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = tempCameraFilePath?.let { File(it) }
        if (success && file != null && file.exists() && file.length() > 0L) {
            onDocumentsSelected(listOf(Uri.fromFile(file)), false)
        } else if (success) {
            Log.e("ImportEngine", "Camera capture succeeded but output file was missing or empty")
            onImportError("Captured photo could not be saved. Please try again.")
        }
    }

    fun launchCameraInternal() {
        try {
            val cacheDir = ImportCacheManager.getCacheDir(context)
            val photoFile = File(cacheDir, "cam_${System.currentTimeMillis()}.jpg")
            tempCameraFilePath = photoFile.absolutePath
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                photoFile
            )
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            Log.e("ImportEngine", "Failed to launch camera", e)
            onImportError("Unable to open camera: ${e.localizedMessage ?: "Unknown error"}")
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

    if (showCameraDeniedDialog) {
        PermissionDeniedDialog(
            title = "Camera Permission Off",
            message = "StudyVault needs camera access to snap a photo of your exam paper. You can open Settings to allow Camera, or pick an existing photo from your gallery instead.",
            icon = Icons.Default.NoPhotography,
            alternativeLabel = "Pick from Gallery",
            onAlternativeClick = {
                galleryPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDismiss = { showCameraDeniedDialog = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (currentStep == ImportSourceStep.IMAGES_SUBCHOICE) {
                    IconButton(
                        onClick = { currentStep = ImportSourceStep.MAIN_CHOICE },
                        modifier = Modifier
                            .testTag("import_images_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to import options"
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Column {
                    Text(
                        text = if (currentStep == ImportSourceStep.MAIN_CHOICE) {
                            "Import $slotTitle"
                        } else {
                            "Import Images"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (currentStep == ImportSourceStep.MAIN_CHOICE) {
                            if (onTypeOrPaste != null) {
                                "Choose PDF, Images, or Type or paste"
                            } else {
                                "Choose PDF or Images"
                            }
                        } else {
                            "Select from gallery or take a photo"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("import_sources_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (currentStep == ImportSourceStep.MAIN_CHOICE) {
                    ImportSourceOption(
                        title = "PDF",
                        subtitle = "Exam papers, worksheets, or memos",
                        icon = Icons.Default.Description,
                        iconTint = DeepTeal,
                        onClick = {
                            pdfPickerLauncher.launch(arrayOf("application/pdf"))
                        },
                        testTag = "source_pdf"
                    )

                    ImportSourceOption(
                        title = "Images",
                        subtitle = "Pick from gallery or take a photo",
                        icon = Icons.Default.Image,
                        iconTint = Color(0xFF7C3AED),
                        onClick = {
                            currentStep = ImportSourceStep.IMAGES_SUBCHOICE
                        },
                        testTag = "source_images"
                    )

                    if (onTypeOrPaste != null) {
                        ImportSourceOption(
                            title = "Type or paste",
                            subtitle = typeOrPasteSubtitle,
                            icon = com.example.ui.theme.AppIcons.Edit,
                            iconTint = Color(0xFF0F766E),
                            onClick = onTypeOrPaste,
                            testTag = "source_type_paste"
                        )
                    }
                } else {
                    ImportSourceOption(
                        title = "Pick from Gallery",
                        subtitle = "Select photos or screenshots (single or multiple)",
                        icon = Icons.Default.PhotoLibrary,
                        iconTint = Color(0xFF7C3AED),
                        onClick = {
                            galleryPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        testTag = "source_images_gallery"
                    )

                    ImportSourceOption(
                        title = "Take Photo",
                        subtitle = "Capture a page with your camera",
                        icon = Icons.Default.CameraAlt,
                        iconTint = Color(0xFF2563EB),
                        onClick = {
                            startCameraFlow()
                        },
                        testTag = "source_images_camera"
                    )
                }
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
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(10.dp),
                color = iconTint.copy(alpha = 0.12f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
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
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

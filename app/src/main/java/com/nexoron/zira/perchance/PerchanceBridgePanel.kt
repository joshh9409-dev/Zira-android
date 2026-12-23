package com.nexoron.zira.perchance

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Drop this panel into Zira's existing image studio screen.
 * onImageSelected receives a content:// URI. Persist permission if the
 * app needs long-term access, or copy the image into app-private storage.
 */
@Composable
fun PerchanceBridgePanel(
    prompt: String,
    onImageSelected: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImageSelected(uri)
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Perchance image generator")
        Text("Zira prepares the prompt. Perchance creates the image. Import it back here.")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = prompt.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                onClick = { PerchanceBridge.copyPrompt(context, prompt) }
            ) { Text("Copy prompt") }

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { runCatching { PerchanceBridge.openGenerator(context) }.onFailure { android.widget.Toast.makeText(context, "No browser available.", android.widget.Toast.LENGTH_SHORT).show() } }
            ) { Text("Open Perchance") }
        }
        OutlinedButton(
            enabled = prompt.isNotBlank(),
            onClick = { PerchanceBridge.sharePrompt(context, prompt) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Share prompt") }

        Button(
            onClick = { imagePicker.launch(arrayOf("image/*")) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Import generated image") }
    }
}

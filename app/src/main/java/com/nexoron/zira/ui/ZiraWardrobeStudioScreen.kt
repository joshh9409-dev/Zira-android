package com.nexoron.zira.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val WardrobeBlue = Color(0xFF55C8FF)
private val WardrobeSoft = Color(0xFFB9E9FF)
private val WardrobeGold = Color(0xFFFFC96B)
private val WardrobeBg = Color(0xFF041426)

data class WardrobeOutfitOption(
    val id: String,
    val name: String,
    val category: String,
    val description: String
)

val defaultWardrobeOptions = listOf(
    WardrobeOutfitOption("professional", "Command", "Professional",
        "Dark metallic commandwear, electric-blue seams and restrained gold accents."),
    WardrobeOutfitOption("inventor", "Inventor", "Technical",
        "Practical futuristic technical layers with blue holographic circuitry."),
    WardrobeOutfitOption("casual", "Casual", "Relaxed",
        "Relaxed elegant charcoal styling with soft electric-blue trim."),
    WardrobeOutfitOption("glamour", "Glamour", "Evening",
        "Glamorous, tasteful evening fashion with a sleek silhouette and blue highlights."),
    WardrobeOutfitOption("playful", "Playful", "Fashion",
        "Bold fashion-forward styling with coordinated accessories."),
    WardrobeOutfitOption("lingerie_inspired", "After-hours", "Lingerie-inspired",
        "Tasteful adult fashion editorial styling, opaque coverage and elegant holographic details.")
)

/**
 * Wardrobe studio UI for the existing Zira hologram app.
 * All backend, memory and image-provider work is exposed through callbacks.
 */
@Composable
fun ZiraWardrobeStudioScreen(
    outfits: List<WardrobeOutfitOption> = defaultWardrobeOptions,
    selectedOutfitId: String = "professional",
    selfStylingEnabled: Boolean = true,
    galleryImageRefs: List<String> = emptyList(),
    onOutfitSelected: (String) -> Unit = {},
    onSelfStylingChanged: (Boolean) -> Unit = {},
    onSavePreferences: (colours: List<String>, styles: List<String>) -> Unit = { _, _ -> },
    onPreviewPrompt: (scene: String, extraDirection: String, outfitId: String) -> Unit = { _, _, _ -> },
    onConfirmedGenerate: (scene: String, extraDirection: String, outfitId: String) -> Unit = { _, _, _ -> },
    onBack: () -> Unit = {}
) {
    var scene by remember { mutableStateOf("Zira in her spacecraft command room") }
    var extra by remember { mutableStateOf("") }
    var colours by remember { mutableStateOf("electric blue, black, gold") }
    var styles by remember { mutableStateOf("sleek, futuristic, elegant") }
    var pendingGenerate by remember { mutableStateOf(false) }
    val selected = outfits.firstOrNull { it.id == selectedOutfitId } ?: outfits.firstOrNull()

    if (pendingGenerate) {
        AlertDialog(
            onDismissRequest = { pendingGenerate = false },
            containerColor = Color(0xFF0A2037),
            title = { Text("Generate Zira image?", color = Color.White) },
            text = {
                Text(
                    "Prepare this prompt for manual use in Perchance? Nothing is uploaded automatically.",
                    color = WardrobeSoft
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingGenerate = false
                    selected?.let { onConfirmedGenerate(scene, extra, it.id) }
                }) { Text("PREPARE", color = WardrobeGold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingGenerate = false }) {
                    Text("CANCEL", color = WardrobeSoft)
                }
            }
        )
    }

    Column(
        Modifier.fillMaxSize().background(WardrobeBg).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("NEXORON  /  ZIRA", color = WardrobeBlue, fontSize = 10.sp, letterSpacing = 2.sp)
                Text("WARDROBE & IMAGE STUDIO", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Light)
            }
            TextButton(onClick = onBack) { Text("BACK", color = WardrobeSoft) }
        }

        Text("CHOOSE HER LOOK", color = WardrobeGold, fontSize = 10.sp, letterSpacing = 1.5.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(outfits, key = { it.id }) { outfit ->
                val active = outfit.id == selectedOutfitId
                Surface(
                    color = if (active) Color(0x553B91C6) else Color(0xAA071C31),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (active) WardrobeGold else WardrobeBlue.copy(alpha = 0.45f)),
                    modifier = Modifier.width(118.dp).clickable { onOutfitSelected(outfit.id) }
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(outfit.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(outfit.category.uppercase(), color = WardrobeBlue, fontSize = 8.sp)
                    }
                }
            }
        }

        Surface(
            color = Color(0xAA071C31),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, WardrobeBlue.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(selected?.name ?: "Select an outfit", color = WardrobeGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(selected?.description ?: "", color = WardrobeSoft, fontSize = 11.sp, lineHeight = 16.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("LET ZIRA SELF-STYLE", color = WardrobeSoft, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(
                        checked = selfStylingEnabled,
                        onCheckedChange = onSelfStylingChanged
                    )
                }
            }
        }

        Text("STYLE PREFERENCES", color = WardrobeGold, fontSize = 10.sp, letterSpacing = 1.5.sp)
        StudioTextField("Colours", colours, { colours = it })
        StudioTextField("Styles", styles, { styles = it })
        OutlinedButton(
            onClick = {
                onSavePreferences(
                    colours.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                    styles.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                )
            },
            border = BorderStroke(1.dp, WardrobeBlue),
            modifier = Modifier.fillMaxWidth()
        ) { Text("SAVE PREFERENCES TO ZIRA MEMORY", color = WardrobeSoft, fontSize = 10.sp) }

        Text("CREATE AN IMAGE", color = WardrobeGold, fontSize = 10.sp, letterSpacing = 1.5.sp)
        StudioTextField("Scene or image idea", scene, { scene = it })
        StudioTextField("Extra direction (optional)", extra, { extra = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { selected?.let { onPreviewPrompt(scene, extra, it.id) } },
                border = BorderStroke(1.dp, WardrobeBlue),
                modifier = Modifier.weight(1f)
            ) { Text("PREVIEW", color = WardrobeSoft, fontSize = 10.sp) }
            Button(
                onClick = { if (scene.isNotBlank() && selected != null) pendingGenerate = true },
                modifier = Modifier.weight(1f)
            ) { Text("PREPARE", fontSize = 10.sp) }
        }

        Text("GALLERY  /  ${galleryImageRefs.size} ITEMS", color = WardrobeBlue, fontSize = 9.sp, letterSpacing = 1.sp)
        if (galleryImageRefs.isEmpty()) {
            Text("Import generated images from the prompt panel. Outfit choices affect image prompts, not the 3D mesh.", color = WardrobeSoft, fontSize = 10.sp)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(galleryImageRefs) { ref ->
                    Surface(
                        color = Color(0xFF0A2943),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, WardrobeBlue.copy(alpha = 0.5f))
                    ) { Text(ref, color = WardrobeSoft, fontSize = 9.sp, modifier = Modifier.padding(8.dp)) }
                }
            }
        }
    }
}

@Composable
private fun StudioTextField(label: String, value: String, onValueChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Text(label, color = WardrobeBlue, fontSize = 9.sp)
        Surface(
            color = Color(0xFF071B2E),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, WardrobeBlue.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.sp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp)
            )
        }
    }
}

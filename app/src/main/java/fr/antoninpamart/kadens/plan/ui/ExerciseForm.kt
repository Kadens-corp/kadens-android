package fr.antoninpamart.kadens.plan.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.model.*
import java.io.ByteArrayOutputStream
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Créer un exercice. Toucher un muscle une fois le met en principal, deux fois en secondaire. */
@Composable
fun ExerciseFormScreen(route: Route.ExerciseForm, catalog: Catalog, model: PlanViewModel, connected: Boolean) {
    val known = catalog.library[route.key]
    var name by rememberSaveable { mutableStateOf(known?.name ?: route.name) }
    var other by rememberSaveable { mutableStateOf(known?.nameEn.orEmpty()) }
    var activity by rememberSaveable { mutableStateOf(known?.activity ?: Activity.GYM) }
    var primary by rememberSaveable { mutableStateOf(known?.primary.orEmpty()) }
    var secondary by rememberSaveable { mutableStateOf(known?.let { it.areas - it.primary.toSet() }.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(known?.description.orEmpty()) }
    var video by rememberSaveable { mutableStateOf(known?.videoUrl.orEmpty()) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current
    val chooser = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) photo = uri }
    val validVideo = video.isBlank() || Regex("https?://\\S+\\.\\S+").matches(video.trim())
    val ready = name.isNotBlank() && validVideo && (primary.isNotEmpty() || activity != Activity.GYM)
    val touch = { area: TargetArea ->
        when (area) {
            in primary -> { primary = primary - area; secondary = secondary + area }
            in secondary -> secondary = secondary - area
            else -> primary = primary + area
        }
    }

    ScrollScreen(if (known == null) "Nouvel exercice" else "Modifier l'exercice", model::back) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(14.dp)) {
            // La langue choisie sur le site met le nom anglais en premier.
            val english = catalog.planning?.exerciseLanguage == "en"
            TextBox(name, { name = it.take(255) }, if (english && known != null) "Nom anglais" else "Nom")
            ChoiceGrid(Activity.entries, 3) { it, cell -> Choice(it.label, it == activity, cell) { activity = it } }
            SectionTitle("Muscles travaillés")
            Hint("Touche une fois : principal, 1 par série. Deux fois : secondaire, 0,5. Trois fois : rien.")
            BodyMap(catalog.body, primary.associateWith { FULL_LOAD } + secondary.associateWith { FULL_LOAD / 3 }, Modifier.height(260.dp)) { it?.let(touch) }
            ChoiceGrid(TargetArea.entries, 3) { area, cell ->
                val role = when (area) { in primary -> "principal"; in secondary -> "secondaire"; else -> null }
                Choice(if (role == null) area.label else "${area.label}\n$role", area in primary, cell, name = "${area.label}, ${role ?: "non travaillé"}") { touch(area) }
            }
            if (activity == Activity.GYM && primary.isEmpty()) Hint("Il faut au moins un muscle principal.", color = Kadens.AccentDark)
            TextBox(other, { other = it.take(255) }, if (english && known != null) "Nom français" else "Nom anglais (facultatif)")
            TextBox(description, { description = it.take(5000) }, "Description (facultatif)", lines = 3)
            TextBox(video, { video = it.take(255) }, "Lien d'une vidéo (facultatif)", type = KeyboardType.Uri)
            if (!validVideo) Hint("Un lien commence par https://", color = Kadens.AccentDark)
            if (connected) SecondaryButton(if (photo == null) "Choisir une photo" else "Photo choisie, en changer", Modifier.fillMaxWidth()) { chooser.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
            PrimaryButton(if (known == null) "Créer l'exercice" else "Enregistrer", enabled = ready) {
                val swapped = english && known != null
                val exercise = Exercise(
                    key = known?.key ?: newId(),
                    // L'envoi attend le nom français dans `name`, quel que soit l'ordre d'affichage.
                    name = if (swapped) other.trim().ifEmpty { name.trim() } else name.trim(),
                    nameEn = (if (swapped) name else other).trim().ifEmpty { null },
                    activity = activity, areas = primary + secondary, primary = primary,
                    description = description.trim(), videoUrl = video.trim().ifEmpty { null }, imageUrl = known?.imageUrl, mine = true,
                )
                model.saveExercise(route, exercise, photo?.let { runCatching { context.contentResolver.let { files -> ImageDecoder.decodeBitmap(ImageDecoder.createSource(files, it), ::fit) }.toJpeg() }.getOrNull() })
            }
        }
    }
}

private const val PHOTO_SIZE = 1080

/** Une photo de téléphone fait 12 millions de pixels : on la lit déjà réduite. */
private fun fit(decoder: ImageDecoder, info: ImageDecoder.ImageInfo, @Suppress("UNUSED_PARAMETER") source: ImageDecoder.Source) {
    val scale = PHOTO_SIZE * 1.5f / minOf(info.size.width, info.size.height)
    if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
}

/** Le centre de la photo, au format exact que le site accepte : un carré de 1080 pixels. */
private fun Bitmap.toJpeg(): ByteArray {
    val side = minOf(width, height)
    val square = Bitmap.createBitmap(PHOTO_SIZE, PHOTO_SIZE, Bitmap.Config.ARGB_8888)
    val left = (width - side) / 2
    val top = (height - side) / 2
    // Le JPEG n'a pas de transparence : un fond blanc, sinon elle vire au noir.
    Canvas(square).apply { drawColor(Color.WHITE) }.drawBitmap(this, Rect(left, top, left + side, top + side), Rect(0, 0, PHOTO_SIZE, PHOTO_SIZE), Paint(Paint.FILTER_BITMAP_FLAG))

    return ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
}

/** Une image du site. Hors réseau, elle ne prend pas de place. */
@Composable
fun RemoteImage(url: String, label: String, modifier: Modifier = Modifier) {
    var image by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        image = withContext(Dispatchers.IO) { runCatching { URL(url).openStream().use(BitmapFactory::decodeStream)?.asImageBitmap() }.getOrNull() }
    }
    image?.let { Image(it, label, modifier, contentScale = ContentScale.FillWidth) }
}

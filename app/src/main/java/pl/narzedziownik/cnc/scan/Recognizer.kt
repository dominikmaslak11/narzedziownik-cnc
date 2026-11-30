package pl.narzedziownik.cnc.scan

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import pl.narzedziownik.cnc.domain.LabelReader
import pl.narzedziownik.cnc.domain.ProductCode

/** Kod odczytany aparatem. */
data class ScannedCode(val raw: String, val key: String)

fun Barcode.toScannedCode(): ScannedCode? {
    val raw = rawValue?.takeIf { it.isNotBlank() } ?: return null
    val gs1 = format == Barcode.FORMAT_DATA_MATRIX || format == Barcode.FORMAT_CODE_128 ||
        format == Barcode.FORMAT_QR_CODE
    return ScannedCode(raw, ProductCode.key(raw, gs1))
}

/** Rozpoznaje kody i cechy na zdjęciu. Modele działają na telefonie. */
fun readPhoto(
    context: Context,
    uri: Uri,
    onResult: (codes: List<ScannedCode>, designations: List<String>) -> Unit,
    onError: (String) -> Unit,
) {
    val image = try {
        InputImage.fromFilePath(context, uri)
    } catch (e: Exception) {
        Log.w("Skaner", "Nie można otworzyć zdjęcia", e)
        onError("Nie można otworzyć zdjęcia")
        return
    }
    val barcodes = BarcodeScanning.getClient()
    val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val barcodeTask = barcodes.process(image)
    val textTask = text.process(image)
    Tasks.whenAllComplete(barcodeTask, textTask).addOnCompleteListener {
        val codes = if (barcodeTask.isSuccessful) barcodeTask.result.mapNotNull { it.toScannedCode() } else emptyList()
        val lines = if (textTask.isSuccessful) textTask.result.text else ""
        val found = LabelReader.find((listOf(lines) + codes.map { it.raw }).joinToString("\n"))
        Log.i("Skaner", "Zdjęcie: kody ${codes.map { it.key }}, cechy $found")
        if (!barcodeTask.isSuccessful && !textTask.isSuccessful) onError("Rozpoznawanie nieudane")
        else onResult(codes, found)
        barcodes.close()
        text.close()
    }
}

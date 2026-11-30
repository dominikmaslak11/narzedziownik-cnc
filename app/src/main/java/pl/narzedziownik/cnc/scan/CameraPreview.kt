package pl.narzedziownik.cnc.scan

import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import pl.narzedziownik.cnc.domain.LabelReader

/** Podgląd z aparatu; każdą analizowaną klatkę przekazuje do [onFrame]. */
@Composable
fun CameraPreview(
    torch: Boolean,
    onFrame: (codes: List<ScannedCode>, designations: List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val callback by rememberUpdatedState(onFrame)
    val controller = remember { LifecycleCameraController(context) }

    DisposableEffect(owner) {
        val executor = ContextCompat.getMainExecutor(context)
        val barcodes = BarcodeScanning.getClient()
        val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        controller.setImageAnalysisAnalyzer(
            executor,
            MlKitAnalyzer(listOf(barcodes, text), ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL, executor) { result ->
                val codes = result.getValue(barcodes).orEmpty().mapNotNull { it.toScannedCode() }
                val lines = result.getValue(text)?.text.orEmpty()
                val found = LabelReader.find((listOf(lines) + codes.map { it.raw }).joinToString("\n"))
                callback(codes, found)
            },
        )
        controller.bindToLifecycle(owner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            barcodes.close()
            text.close()
        }
    }
    LaunchedEffect(torch) { controller.enableTorch(torch) }

    AndroidView(
        factory = {
            PreviewView(it).apply {
                // Tryb zgodny pozwala poprawnie przewijać i przycinać podgląd.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
            }
        },
        modifier = modifier,
    )
}

package com.example.executorchllamademo.food

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import org.pytorch.executorch.Module
import org.pytorch.executorch.Tensor
import org.pytorch.executorch.EValue

class FoodClassifier(private val context: Context) {

    private val modelAssetPath =
        "food_classifier/food101_mobilenet_v2.pte"

    private val labelsAssetPath =
        "food_classifier/food101_labels.txt"

    private var foodModule: Module? = null

    fun loadModel() {
        if (foodModule != null) return

        val modelFile = prepareModelFile()
        foodModule = Module.load(modelFile.absolutePath)
    }

    fun classifyImageUri(uri: Uri): FoodPrediction {
        val source = ImageDecoder.createSource(context.contentResolver, uri)

        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE

            // Decode near the preprocessing resolution, not at full camera size.
            val width = info.size.width
            val height = info.size.height
            val scale = 512.0 / minOf(width, height)

            if (scale < 1.0) {
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1)
                )
            }
        }

        return try {
            classifyFood(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun preprocessImage(bitmap: Bitmap): FloatArray {
        val inputSize = 224
        val resizeSize = 256

        require(bitmap.width > 0 && bitmap.height > 0)

        val scale = resizeSize.toFloat() /
            minOf(bitmap.width, bitmap.height)

        val newWidth = kotlin.math.round(bitmap.width * scale)
            .toInt().coerceAtLeast(inputSize)
        val newHeight = kotlin.math.round(bitmap.height * scale)
            .toInt().coerceAtLeast(inputSize)

        val resized = Bitmap.createScaledBitmap(
            bitmap, newWidth, newHeight, true
        )

        val left = (newWidth - inputSize) / 2
        val top = (newHeight - inputSize) / 2

        val cropped = Bitmap.createBitmap(
            resized, left, top, inputSize, inputSize
        )

        val pixels = IntArray(inputSize * inputSize)
        cropped.getPixels(
            pixels, 0, inputSize, 0, 0, inputSize, inputSize
        )

        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)

        val channelSize = inputSize * inputSize
        val input = FloatArray(3 * channelSize)

        for (i in pixels.indices) {
            val pixel = pixels[i]

            val r = ((pixel shr 16) and 0xFF) / 255f
            val g = ((pixel shr 8) and 0xFF) / 255f
            val b = (pixel and 0xFF) / 255f

            input[i] = (r - mean[0]) / std[0]
            input[channelSize + i] = (g - mean[1]) / std[1]
            input[2 * channelSize + i] = (b - mean[2]) / std[2]
        }

        if (cropped !== resized) cropped.recycle()
        if (resized !== bitmap) resized.recycle()

        return input
    }

    data class FoodPrediction(
        val foodName: String,
        val confidence: Float
    )

    fun classifyFood(bitmap: Bitmap): FoodPrediction {
        loadModel()

        val labels = loadLabels()
        require(labels.size == 101) {
            "Expected 101 food labels, found ${labels.size}"
        }

        val imageData = preprocessImage(bitmap)

        val inputTensor = Tensor.fromBlob(
            imageData,
            longArrayOf(1, 3, 224, 224)
        )

        val outputs = requireNotNull(foodModule).forward(
            EValue.from(inputTensor)
        )

        require(outputs.isNotEmpty() && outputs[0].isTensor) {
            "Food classifier returned no tensor output"
        }

        val scores = outputs[0].toTensor().getDataAsFloatArray()

        require(scores.size == labels.size) {
            "Expected ${labels.size} scores, found ${scores.size}"
        }

        val maxScore = scores.maxOrNull()
            ?: error("Food classifier returned empty scores")

        val bestIndex = scores.indices.maxByOrNull { scores[it] }!!

        // Convert model logits to a softmax probability.
        val expScores = scores.map {
            kotlin.math.exp((it - maxScore).toDouble())
        }

        val probability =
            (expScores[bestIndex] / expScores.sum()).toFloat()

        return FoodPrediction(
            foodName = labels[bestIndex],
            confidence = probability
        )
    }

    fun prepareModelFile(): File {
        val modelDir = File(context.filesDir, "food_classifier")
        modelDir.mkdirs()

        val modelFile = File(modelDir, "food101_mobilenet_v2.pte")

        if (!modelFile.exists() || modelFile.length() == 0L) {
            context.assets.open(modelAssetPath).use { input ->
                modelFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }

        return modelFile
    }

    fun loadLabels(): List<String> {
        return context.assets.open(labelsAssetPath)
            .bufferedReader()
            .use { reader ->
                reader.readLines().filter { it.isNotBlank() }
            }
    }
}

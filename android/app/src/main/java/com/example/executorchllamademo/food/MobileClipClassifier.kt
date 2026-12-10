package com.example.executorchllamademo.food

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.sqrt
import org.pytorch.executorch.EValue
import org.pytorch.executorch.Module
import org.pytorch.executorch.Tensor

class MobileClipClassifier(private val context: Context) {

    data class Prediction(
        val foodName: String,
        val similarity: Float
    )

    private var module: Module? = null
    private var labels: List<String>? = null
    private var textEmbeddings: FloatArray? = null

    fun loadModel() {
        if (module != null) return

        val modelDir = File(context.filesDir, "mobileclip2")
        modelDir.mkdirs()

        val modelFile = File(modelDir, "mobileclip2_s0_image_encoder.pte")

        if (!modelFile.exists() || modelFile.length() == 0L) {
            context.assets.open(
                "mobileclip2/mobileclip2_s0_image_encoder.pte"
            ).use { input ->
                modelFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }

        module = Module.load(modelFile.absolutePath)

        val loadedLabels = context.assets.open(
            "mobileclip2/food_labels.txt"
        ).bufferedReader().use { reader ->
            reader.readLines().filter { it.isNotBlank() }
        }

        val bytes = context.assets.open(
            "mobileclip2/food_embeddings.bin"
        ).use { it.readBytes() }

        require(bytes.size == loadedLabels.size * 512 * 4) {
            "MobileCLIP2 embedding size does not match food labels"
        }

        val floats = ByteBuffer.wrap(bytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asFloatBuffer()

        val embeddings = FloatArray(floats.remaining())
        floats.get(embeddings)

        labels = loadedLabels
        textEmbeddings = embeddings
    }

    fun classifyImageUri(uri: Uri): Prediction {
        val source = ImageDecoder.createSource(context.contentResolver, uri)

        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE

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

    fun classifyFood(bitmap: Bitmap): Prediction {
        loadModel()

        val input = preprocessImage(bitmap)
        val tensor = Tensor.fromBlob(
            input,
            longArrayOf(1, 3, 256, 256)
        )

        val outputs = requireNotNull(module).forward(
            EValue.from(tensor)
        )

        require(outputs.isNotEmpty() && outputs[0].isTensor) {
            "MobileCLIP2 returned no tensor output"
        }

        val imageFeatures = outputs[0].toTensor().getDataAsFloatArray()

        require(imageFeatures.size == 512) {
            "Expected 512 image features, found ${imageFeatures.size}"
        }

        val names = requireNotNull(labels)
        val embeddings = requireNotNull(textEmbeddings)

        val imageNorm = sqrt(
            imageFeatures.sumOf { (it * it).toDouble() }
        ).toFloat()

        require(imageNorm > 0f && imageNorm.isFinite()) {
            "Invalid MobileCLIP2 image embedding"
        }

        var bestIndex = -1
        var bestScore = Float.NEGATIVE_INFINITY

        for (index in names.indices) {
            var dot = 0f
            val offset = index * 512

            for (dimension in 0 until 512) {
                dot += imageFeatures[dimension] *
                    embeddings[offset + dimension]
            }

            val similarity = dot / imageNorm

            if (similarity > bestScore) {
                bestScore = similarity
                bestIndex = index
            }
        }

        require(bestIndex >= 0 && bestScore.isFinite()) {
            "MobileCLIP2 could not produce a prediction"
        }

        return Prediction(
            foodName = names[bestIndex],
            similarity = bestScore
        )
    }

    private fun preprocessImage(bitmap: Bitmap): FloatArray {
        val size = 256
        require(bitmap.width > 0 && bitmap.height > 0)

        val scale = size.toFloat() /
            minOf(bitmap.width, bitmap.height)

        val width = (bitmap.width * scale)
            .roundToInt().coerceAtLeast(size)
        val height = (bitmap.height * scale)
            .roundToInt().coerceAtLeast(size)

        val resized = Bitmap.createScaledBitmap(
            bitmap, width, height, true
        )

        val cropped = Bitmap.createBitmap(
            resized,
            (width - size) / 2,
            (height - size) / 2,
            size,
            size
        )

        val pixels = IntArray(size * size)
        cropped.getPixels(pixels, 0, size, 0, 0, size, size)

        val channelSize = size * size
        val input = FloatArray(3 * channelSize)

        for (i in pixels.indices) {
            val pixel = pixels[i]

            input[i] = ((pixel shr 16) and 255) / 255f
            input[channelSize + i] = ((pixel shr 8) and 255) / 255f
            input[2 * channelSize + i] = (pixel and 255) / 255f
        }

        if (cropped !== resized) cropped.recycle()
        if (resized !== bitmap) resized.recycle()

        return input
    }
}

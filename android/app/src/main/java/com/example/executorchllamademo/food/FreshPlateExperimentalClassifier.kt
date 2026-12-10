package com.example.executorchllamademo.food

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FreshPlateExperimentalClassifier(context: Context): AutoCloseable {
    data class Prediction(val label: String, val score: Float)
    private val labels = context.assets.open("freshplate/labels.txt").bufferedReader().use { it.readLines().filter { s -> s.isNotBlank() } }
    private val model = context.assets.open("freshplate/food_classifier_fp16.tflite").use { it.readBytes() }.let { bytes -> ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() } }
    private val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(1))
    init { require(interpreter.getInputTensor(0).shape().contentEquals(intArrayOf(1,224,224,3))); require(interpreter.getOutputTensor(0).shape().contentEquals(intArrayOf(1,labels.size))) }
    @Synchronized fun classify(bitmap: Bitmap): List<Prediction> {
        val resized = Bitmap.createScaledBitmap(bitmap,224,224,true)
        val pixels = IntArray(224*224); resized.getPixels(pixels,0,224,0,0,224,224)
        val input = ByteBuffer.allocateDirect(224*224*3*4).order(ByteOrder.nativeOrder())
        for (pixel in pixels) { input.putFloat(((pixel shr 16) and 255).toFloat()); input.putFloat(((pixel shr 8) and 255).toFloat()); input.putFloat((pixel and 255).toFloat()) }
        input.rewind(); val output = Array(1) { FloatArray(labels.size) }; interpreter.run(input,output)
        return labels.indices.sortedByDescending { output[0][it] }.take(3).map { Prediction(labels[it],output[0][it]) }
    }
    override fun close() = interpreter.close()
}

package com.example.executorchllamademo

import android.app.Activity
import android.os.Bundle
import android.graphics.BitmapFactory
import android.widget.TextView
import android.os.SystemClock
import com.example.executorchllamademo.food.MobileClipClassifier
import com.example.executorchllamademo.food.FoodClassifier
import com.example.executorchllamademo.food.OfflineNutritionCalculator
import com.example.executorchllamademo.food.OfflineNutritionCatalog
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

class FreshPlateBridgeActivity : Activity() {

    companion object {
        private val worker = Executors.newSingleThreadExecutor()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val status = TextView(this)
        status.text = "FreshPlate Android Bridge"
        status.textSize = 22f
        status.setPadding(32, 48, 32, 32)
        setContentView(status)

        val jobId = intent.getStringExtra("job_id") ?: ""

        if (!jobId.matches(Regex("[a-f0-9]{32}"))) {
            finish()
            return
        }

        val root = File(filesDir, "freshplate_bridge")
        val job = File(root, jobId)
        val requestFile = File(job, "request.json")

        if (!requestFile.isFile) {
            finish()
            return
        }

        worker.execute {
            val started = SystemClock.elapsedRealtime()

            val result = try {
                val request = JSONObject(requestFile.readText())

                when (request.getString("action")) {
                    "health" -> JSONObject()
                        .put("status", "ok")
                        .put("device", android.os.Build.MODEL)
                        .put("execution", "android")

                    "recognize" -> recognize(job)

                    "nutrition" -> nutrition(
                        request.getString("food_name")
                    )

                    else -> error("Unsupported action")
                }

            } catch (e: Exception) {
                JSONObject()
                    .put("status", "error")
                    .put("error", e.javaClass.simpleName)
                    .put("message", e.message ?: "Processing failed")
            }

            result.put("job_id", jobId)
            result.put(
                "elapsed_ms",
                SystemClock.elapsedRealtime() - started
            )

            val temporary = File(job, "response.tmp")
            temporary.writeText(result.toString())

            check(
                temporary.renameTo(File(job, "response.json"))
            )

            runOnUiThread {
                status.text = "FreshPlate Bridge\n\n" +
                    result.toString(2)
            }
        }
    }

    private fun recognize(job: File): JSONObject {
        val image = File(job, "image.jpg")

        require(image.isFile)
        require(image.length() in 1L..10485760L)

        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        BitmapFactory.decodeFile(image.absolutePath, bounds)

        require(bounds.outWidth > 0 && bounds.outHeight > 0)

        var sample = 1

        while (
            maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024
        ) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
        }

        val bitmap = BitmapFactory.decodeFile(
            image.absolutePath, options
        ) ?: error("Invalid image")

        return try {
            try {
                val prediction =
                    MobileClipClassifier(applicationContext)
                        .classifyFood(bitmap)

                JSONObject()
                    .put("status", "ok")
                    .put("food_name", prediction.foodName)
                    .put("model", "MobileCLIP2")
                    .put("similarity", prediction.similarity.toDouble())
                    .put("requires_confirmation", true)

            } catch (e: Exception) {
                val prediction =
                    FoodClassifier(applicationContext)
                        .classifyFood(bitmap)

                JSONObject()
                    .put("status", "ok")
                    .put("food_name", prediction.foodName)
                    .put("model", "MobileNetV2")
                    .put("confidence", prediction.confidence.toDouble())
                    .put("requires_confirmation", true)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun nutrition(foodName: String): JSONObject {
        require(foodName.isNotBlank() && foodName.length <= 100)

        val catalog = OfflineNutritionCatalog(applicationContext)

        val estimate =
            OfflineNutritionCalculator(applicationContext)
                .estimate(foodName)

        if (estimate == null) {
            return JSONObject()
                .put("status", "unsupported_food")
                .put("food_name", foodName)
        }

        return JSONObject()
            .put("status", "ok")
            .put("food_name", estimate.foodName)
            .put(
                "serving_grams",
                if (estimate.servingGrams > 0)
                    estimate.servingGrams
                else JSONObject.NULL
            )
            .put("calories_kcal", estimate.caloriesKcal)
            .put("protein_g", estimate.proteinGrams)
            .put("carbohydrates_g", estimate.carbohydratesGrams)
            .put("fat_g", estimate.fatGrams)
            .put("method", catalog.method(foodName))
            .put(
                "preliminary_recipe",
                catalog.isPreliminaryRecipe(foodName)
            )
            .put("source", "Offline USDA FoodData Central")
            .put(
                "note",
                "Approximate values based on reference servings " +
                "or assumed recipes. Portion size is not measured " +
                "from the photograph."
            )
    }
}

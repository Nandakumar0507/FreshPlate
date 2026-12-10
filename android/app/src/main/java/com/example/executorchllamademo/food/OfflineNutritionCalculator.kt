package com.example.executorchllamademo.food

import android.content.Context

data class NutritionEstimate(
    val foodName: String,
    val servingGrams: Int,
    val caloriesKcal: Double,
    val proteinGrams: Double,
    val carbohydratesGrams: Double,
    val fatGrams: Double
)

class OfflineNutritionCalculator(context: Context) {

    private val database = UsdaDatabase(context.applicationContext)
    private val catalog = OfflineNutritionCatalog(context.applicationContext)

    // Preserve the original chicken biryani recipe.
    private val chickenBiryaniIngredients = listOf(
        168935L to 160.0,
        171477L to 75.0,
        172370L to 15.0
    )

    fun estimate(foodName: String): NutritionEstimate? {
        val normalized = foodName.trim()
            .lowercase(java.util.Locale.ROOT)
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")

        val method = catalog.method(normalized) ?: return null

        if (normalized == "chicken biryani") {
            return calculateRecipe(
                foodName,
                chickenBiryaniIngredients,
                250
            )
        }

        return when (method) {
            "existing_reference", "usda_reference" -> {
                val fdcId = catalog.referenceFdcId(normalized)
                    ?: return null
                val serving = catalog.servingGrams(normalized)
                    ?: return null

                calculateRecipe(
                    foodName,
                    listOf(fdcId to serving.toDouble()),
                    serving
                )
            }

            "assumed_recipe" -> {
                val ingredients = catalog.ingredients(normalized)
                if (ingredients.isEmpty()) return null

                // A zero serving weight indicates that the finished
                // cooked serving weight has not been established.
                // Ingredient weights are still used for nutrition totals.
                val serving = catalog.servingGrams(normalized) ?: 0

                calculateRecipe(foodName, ingredients, serving)
            }

            "existing_recipe" -> {
                null
            }

            else -> null
        }
    }

    private fun calculateRecipe(
        foodName: String,
        ingredients: List<Pair<Long, Double>>,
        servingGrams: Int
    ): NutritionEstimate? {

        var calories = 0.0
        var protein = 0.0
        var carbohydrates = 0.0
        var fat = 0.0

        database.openReadOnly().use { db ->
            for ((fdcId, grams) in ingredients) {
                db.rawQuery(
                    """
                    SELECT calories_kcal, protein_g,
                           carbohydrates_g, fat_g
                    FROM food_nutrients
                    WHERE fdc_id = ?
                    """.trimIndent(),
                    arrayOf(fdcId.toString())
                ).use { cursor ->
                    if (!cursor.moveToFirst()) return null

                    val multiplier = grams / 100.0

                    calories += cursor.getDouble(0) * multiplier
                    protein += cursor.getDouble(1) * multiplier
                    carbohydrates += cursor.getDouble(2) * multiplier
                    fat += cursor.getDouble(3) * multiplier
                }
            }
        }

        return NutritionEstimate(
            foodName = foodName,
            servingGrams = servingGrams,
            caloriesKcal = calories,
            proteinGrams = protein,
            carbohydratesGrams = carbohydrates,
            fatGrams = fat
        )
    }
}

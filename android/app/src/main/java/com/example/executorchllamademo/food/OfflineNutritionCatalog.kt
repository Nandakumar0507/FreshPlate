package com.example.executorchllamademo.food

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * Offline catalog of recognized foods and their nutrition mappings.
 *
 * Recipe ingredients and serving sizes are assumptions.
 * They are not quantities measured from a photograph.
 */
class OfflineNutritionCatalog(context: Context) {

    private val foods: JSONObject

    init {
        val json = context.applicationContext.assets.open(
            "nutrition/nutrition_172_food_mappings.json"
        ).bufferedReader(Charsets.UTF_8).use { it.readText() }

        foods = JSONObject(json).getJSONObject("foods")

        require(foods.length() == 172) {
            "Expected 172 nutrition mappings, found ${foods.length()}"
        }
    }

    private fun normalize(foodName: String): String {
        return foodName.trim()
            .lowercase(Locale.ROOT)
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
    }

    fun find(foodName: String): JSONObject? {
        return foods.optJSONObject(normalize(foodName))
    }

    fun method(foodName: String): String? {
        return find(foodName)?.optString("method")
    }

    fun isPreliminaryRecipe(foodName: String): Boolean {
        val item = find(foodName) ?: return false
        return item.optString("method") == "assumed_recipe" &&
            !item.optBoolean("approved", false)
    }

    fun servingGrams(foodName: String): Int? {
        val item = find(foodName) ?: return null
        if (item.isNull("serving_grams")) return null

        val grams = item.optInt("serving_grams", 0)
        return grams.takeIf { it > 0 }
    }

    fun ingredients(foodName: String): List<Pair<Long, Double>> {
        val item = find(foodName) ?: return emptyList()

        val array = item.optJSONArray("ingredients")
            ?: item.optJSONArray("recipe_ingredients")
            ?: return emptyList()

        return buildList {
            for (i in 0 until array.length()) {
                val ingredient = array.getJSONObject(i)

                val fdcId = ingredient.getLong("fdc_id")
                val grams = ingredient.getDouble("grams")

                require(fdcId > 0 && grams > 0) {
                    "Invalid recipe ingredient for $foodName"
                }

                add(fdcId to grams)
            }
        }
    }

    fun referenceFdcId(foodName: String): Long? {
        val item = find(foodName) ?: return null
        if (item.isNull("candidate_fdc_id")) return null

        return item.optLong("candidate_fdc_id", 0L)
            .takeIf { it > 0 }
    }

    fun referenceDescription(foodName: String): String? {
        val item = find(foodName) ?: return null

        return item.optString("candidate_description")
            .takeIf { it.isNotBlank() }
    }

    fun nutritionBasis(foodName: String): String? {
        return find(foodName)?.optString("nutrition_basis")
            ?.takeIf { it.isNotBlank() }
    }

    fun servingBasis(foodName: String): String? {
        return find(foodName)?.optString("serving_basis")
            ?.takeIf { it.isNotBlank() }
    }
}

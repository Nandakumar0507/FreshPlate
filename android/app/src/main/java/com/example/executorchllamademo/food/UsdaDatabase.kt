package com.example.executorchllamademo.food

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Provides read-only access to the bundled USDA nutrition database.
 * The original asset is never modified.
 */
class UsdaDatabase(private val context: Context) {

    private val databaseFile: File
        get() = File(context.filesDir, "usda_nutrition.db")

    @Synchronized
    fun openReadOnly(): SQLiteDatabase {
        val file = databaseFile

        if (!file.exists()) {
            val temporaryFile = File(context.filesDir, "usda_nutrition.db.tmp")

            try {
                context.assets.open("nutrition/usda_nutrition.db").use { input ->
                    temporaryFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                if (!temporaryFile.renameTo(file)) {
                    throw IllegalStateException("Could not install USDA database")
                }
            } finally {
                if (temporaryFile.exists()) {
                    temporaryFile.delete()
                }
            }
        }

        return SQLiteDatabase.openDatabase(
            file.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
    }
}

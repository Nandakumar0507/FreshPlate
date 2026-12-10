package com.example.executorchllamademo

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import android.graphics.BitmapFactory
import android.widget.TextView
import android.view.WindowManager
import com.example.executorchllamademo.food.FoodClassifier
import java.io.File
import java.util.Locale

class FreshPlateBenchmarkActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        val view = TextView(this)
        view.text = "MobileNetV2 benchmark running"
        setContentView(view)

        Thread {
            val status = File(filesDir, "freshplate_v2_status.txt")
            val output = File(filesDir, "freshplate_v2_benchmark.csv")

            status.writeText("RUNNING")

            try {
                val root = "freshplate/android_test_images"

                val classes = assets.list(root)!!.sorted()
                require(classes.size == 101)

                fun norm(s: String): String =
                    s.trim().lowercase(Locale.ROOT).replace('_', ' ')

                fun q(s: String): String =
                    "\"" + s.replace("\"", "\"\"") + "\""

                val classifier = FoodClassifier(this)

                val loadStart = SystemClock.elapsedRealtimeNanos()
                classifier.loadModel()
                val loadMs =
                    (SystemClock.elapsedRealtimeNanos() - loadStart) / 1e6

                val first = classes.first()
                val firstName = assets.list("$root/$first")!!.first()

                val warm = assets.open("$root/$first/$firstName").use {
                    BitmapFactory.decodeStream(it)
                }

                try {
                    repeat(3) {
                        classifier.classifyFood(warm)
                    }
                } finally {
                    warm.recycle()
                }

                var count = 0

                output.bufferedWriter().use { writer ->

                    writer.write(
                        "label,image,v2_top1,v2_ms,v2_correct,pss_mib\n"
                    )

                    for (label in classes) {
                        for (name in assets.list("$root/$label")!!.sorted()) {

                            val bitmap = assets.open(
                                "$root/$label/$name"
                            ).use {
                                BitmapFactory.decodeStream(it)
                            }

                            try {
                                val start = SystemClock.elapsedRealtimeNanos()

                                val prediction =
                                    classifier.classifyFood(bitmap)

                                val ms =
                                    (SystemClock.elapsedRealtimeNanos() - start) / 1e6

                                val correct =
                                    norm(prediction.foodName) == norm(label)

                                val pss = Debug.getPss() / 1024.0

                                writer.write(
                                    listOf(
                                        q(label),
                                        q(name),
                                        q(prediction.foodName),
                                        ms.toString(),
                                        correct.toString(),
                                        pss.toString()
                                    ).joinToString(",") + "\n"
                                )

                                writer.flush()
                                count++

                                runOnUiThread {
                                    view.text = "MobileNetV2: $count / 101"
                                }

                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }

                require(count == 101)

                File(filesDir, "freshplate_v2_model_load.txt")
                    .writeText("model_load_ms=$loadMs")

                status.writeText("DONE")

                runOnUiThread {
                    view.text = "MobileNetV2 benchmark completed"
                }

            } catch (e: Throwable) {
                status.writeText("ERROR: " + e.stackTraceToString())

                runOnUiThread {
                    view.text = "Benchmark failed: ${e.message}"
                }
            }
        }.start()
    }
}

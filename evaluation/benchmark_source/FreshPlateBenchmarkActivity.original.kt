package com.example.executorchllamademo
import android.app.Activity
import android.os.Bundle
import android.graphics.BitmapFactory
import android.widget.TextView
import android.os.SystemClock
import com.example.executorchllamademo.food.*
import java.io.File
class FreshPlateBenchmarkActivity : Activity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val view = TextView(this); view.text = "Benchmark running; keep app open"; setContentView(view)
  Thread {
   val out = File(filesDir,"freshplate_benchmark.csv")
   val status = File(filesDir,"freshplate_benchmark_status.txt")
   status.writeText("RUNNING")
   try {
    val clip = MobileClipClassifier(this)
    clip.loadModel()
    FreshPlateExperimentalClassifier(this).use { net ->
     val classes = assets.list("freshplate/android_test_images")!!.sorted()
     fun norm(s:String)=s.trim().lowercase(java.util.Locale.ROOT).replace('_',' ')
     fun q(s:String)="\""+s.replace("\"","\"\"")+"\""
     val first = classes.first(); val firstFile = assets.list("freshplate/android_test_images/$first")!!.first()
     val warm = assets.open("freshplate/android_test_images/$first/$firstFile").use { BitmapFactory.decodeStream(it) }
     repeat(3) { clip.classifyFood(warm); net.classify(warm) }; warm.recycle()
     out.bufferedWriter().use { w ->
      w.write("label,image,clip_top1,clip_ms,net_top1,net_top3,net_ms,clip_correct,net_correct,net_top3_correct\n")
      for (label in classes) for (name in assets.list("freshplate/android_test_images/$label")!!.sorted()) {
       val b=assets.open("freshplate/android_test_images/$label/$name").use { BitmapFactory.decodeStream(it) }
       try {
        var t=SystemClock.elapsedRealtimeNanos(); val c=clip.classifyFood(b); val cm=(SystemClock.elapsedRealtimeNanos()-t)/1e6
        t=SystemClock.elapsedRealtimeNanos(); val n=net.classify(b); val nm=(SystemClock.elapsedRealtimeNanos()-t)/1e6
        w.write(listOf(q(label),q(name),q(c.foodName),cm.toString(),q(n.first().label),q(n.joinToString("|"){it.label}),nm.toString(),(norm(c.foodName)==norm(label)).toString(),(norm(n.first().label)==norm(label)).toString(),n.any{norm(it.label)==norm(label)}.toString()).joinToString(",")+"\n"); w.flush()
       } finally { b.recycle() }
      }
     }
    }
    status.writeText("DONE"); runOnUiThread { view.text="Benchmark complete" }
   } catch(e:Throwable) { status.writeText("ERROR: "+e.stackTraceToString()); runOnUiThread { view.text="Benchmark failed: "+e.message } }
  }.start()
 }
}

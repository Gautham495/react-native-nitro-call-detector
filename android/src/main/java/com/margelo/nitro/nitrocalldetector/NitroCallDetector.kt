package com.margelo.nitro.nitrocalldetector
  
import com.facebook.proguard.annotations.DoNotStrip

@DoNotStrip
class NitroCallDetector : HybridNitroCallDetectorSpec() {
  override fun multiply(a: Double, b: Double): Double {
    return a * b
  }
}

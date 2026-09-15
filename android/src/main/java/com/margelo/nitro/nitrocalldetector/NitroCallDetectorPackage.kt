package com.margelo.nitro.nitrocalldetector

import com.facebook.react.BaseReactPackage
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.module.model.ReactModuleInfoProvider

/**
 * React Native autolinking entry point.
 *
 * Discovered by RN's autolinking at startup. Does two things:
 *
 * 1. Satisfies RN's package contract — Nitro modules don't use the
 *    old bridge, so `getModule` returns `null` and the module info
 *    provider is empty. That's expected.
 * 2. Loads the native library on class init. This triggers the
 *    JNI code Nitrogen generates, which registers
 *    `HybridNitroCallDetector` with the JS runtime so
 *    `NitroModules.createHybridObject<NitroCallDetector>(...)` works.
 *
 * The library name below MUST match `androidCxxLibName` in
 * `nitro.json` (case-sensitive on some filesystems).
 */
class NitroCallDetectorPackage : BaseReactPackage() {
    override fun getModule(name: String, reactContext: ReactApplicationContext): NativeModule? {
        return null
    }

    override fun getReactModuleInfoProvider(): ReactModuleInfoProvider {
        return ReactModuleInfoProvider { HashMap() }
    }

    companion object {
        init {
            System.loadLibrary("nitrocalldetector")
        }
    }
}

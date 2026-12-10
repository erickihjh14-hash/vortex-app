#!/usr/bin/env python3
"""Patch the Capacitor-generated Android project for the embedded server.

- build.gradle: arm64-only, CMake externalNativeBuild for the Node shim,
  legacy jniLibs packaging (extract .so files so dlopen/symlinks work), and a
  release signing config driven by VORTEX_KEYSTORE* env vars.
- MainActivity.java: start NodeBridge in onCreate.
"""
import pathlib
import sys

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "client/android")
gradle_path = root / "app" / "build.gradle"
gradle = gradle_path.read_text()

default_snippet = """    ndk { abiFilters 'arm64-v8a' }
    externalNativeBuild { cmake { arguments "-DANDROID_STL=c++_shared" } }
"""
assert "defaultConfig {" in gradle, "defaultConfig not found"
gradle = gradle.replace("defaultConfig {", "defaultConfig {\n" + default_snippet, 1)

android_snippet = """    ndkVersion "26.1.10909125"
    packaging { jniLibs { useLegacyPackaging true } }
    externalNativeBuild { cmake { path file('src/main/cpp/CMakeLists.txt'); version '3.22.1' } }
    signingConfigs {
        release {
            storeFile file(System.getenv('VORTEX_KEYSTORE') ?: '')
            storePassword System.getenv('VORTEX_KEYSTORE_PASSWORD') ?: ''
            keyAlias 'vortex'
            keyPassword System.getenv('VORTEX_KEY_PASSWORD') ?: ''
        }
    }
    buildTypes { release { signingConfig signingConfigs.release; minifyEnabled false } }
"""
assert "\nandroid {" in gradle, "android block not found"
gradle = gradle.replace("\nandroid {", "\nandroid {\n" + android_snippet, 1)
gradle_path.write_text(gradle)
print("patched", gradle_path)

activity_path = root / "app" / "src" / "main" / "java" / "com" / "vortex" / "app" / "MainActivity.java"
activity = activity_path.read_text()
start_call = "com.vortex.app.NodeBridge.start(this);"
if "super.onCreate" in activity:
    activity = activity.replace(
        "super.onCreate(savedInstanceState);",
        "super.onCreate(savedInstanceState);\n        " + start_call, 1)
else:
    activity = activity.replace(
        "public class MainActivity extends BridgeActivity {}",
        "public class MainActivity extends BridgeActivity {\n"
        "    @Override protected void onCreate(android.os.Bundle savedInstanceState) {\n"
        "        super.onCreate(savedInstanceState);\n"
        "        " + start_call + "\n"
        "    }\n"
        "}")
activity_path.write_text(activity)
print("patched", activity_path)

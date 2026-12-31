package io.screenly.labs.anthias.backend.services

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.opengl.EGL14
import android.opengl.GLES10
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import io.screenly.labs.anthias.AnthiasApplication
import io.screenly.labs.anthias.backend.dto.DeviceInfoResponse
import java.io.BufferedReader
import java.io.InputStreamReader

class DeviceInfoService(private val context: Context) {

    fun getDeviceInfo(): DeviceInfoResponse {
        // ── Uptime ─────────────────────────────────────────────────────────────
        val deviceUptimeS = SystemClock.elapsedRealtime() / 1_000
        val appUptimeS = if (AnthiasApplication.startTimeMs > 0) {
            (System.currentTimeMillis() - AnthiasApplication.startTimeMs) / 1_000
        } else {
            0L
        }

        // ── Memory ─────────────────────────────────────────────────────────────
        val memoryInfo = ActivityManager.MemoryInfo()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        activityManager.getMemoryInfo(memoryInfo)

        // ── Storage ────────────────────────────────────────────────────────────
        val stat = StatFs(Environment.getDataDirectory().path)
        val storageTotal = stat.blockCountLong * stat.blockSizeLong
        val storageFree = stat.availableBlocksLong * stat.blockSizeLong

        // ── Display ────────────────────────────────────────────────────────────
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY)

        var screenWidth = 0
        var screenHeight = 0
        var physicalWidth = 0
        var physicalHeight = 0

        if (display != null) {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            screenWidth = metrics.widthPixels
            screenHeight = metrics.heightPixels

            display.mode?.let { mode ->
                physicalWidth = mode.physicalWidth
                physicalHeight = mode.physicalHeight
            }
        }

        val shellSizes = wmSizeFromShell()
        if (shellSizes != null) {
            physicalWidth = shellSizes.first.x
            physicalHeight = shellSizes.first.y
            screenWidth = shellSizes.second.x
            screenHeight = shellSizes.second.y
        }

        // ── Chipset & GPU ──────────────────────────────────────────────────────
        val socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER.takeIf { it != Build.UNKNOWN }
        } else {
            null
        }
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it != Build.UNKNOWN }
        } else {
            null
        }

        val gpuVendor = systemProperty("ro.hardware.egl").ifEmpty {
            systemProperty("ro.hardware").ifEmpty { "Unknown" }
        }
        val gpuRenderer = queryGpuRenderer()

        val touch = TouchInput.status(context)
        return DeviceInfoResponse(
            deviceUptimeS = deviceUptimeS,
            appUptimeS = appUptimeS,
            deviceManufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            deviceModel = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            androidSdk = Build.VERSION.SDK_INT,
            hardware = Build.HARDWARE,
            board = Build.BOARD,
            socManufacturer = socManufacturer,
            socModel = socModel,
            gpuVendor = gpuVendor,
            gpuRenderer = gpuRenderer,
            ramUsage = memoryInfo.totalMem - memoryInfo.availMem,
            ramTotal = memoryInfo.totalMem,
            storageFree = storageFree,
            storageTotal = storageTotal,
            canDrawOverlays = Settings.canDrawOverlays(context),
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            densityDpi = context.resources.configuration.densityDpi,
            isForeground = AnthiasApplication.isForeground,
            touchscreen = touch.touchscreen,
            touchPanelsInPointerMode = touch.pointerModePanels,
            isMainActivityOnTop = AnthiasApplication.isMainActivityOnTop,
        )
    }

    private fun wmSizeFromShell(): Pair<Point, Point>? = try {
        val reader = BufferedReader(InputStreamReader(Runtime.getRuntime().exec(arrayOf("wm", "size")).inputStream))
        var physical: Point? = null
        var override: Point? = null
        reader.useLines { lines ->
            lines.forEach { line ->
                fun parsePx(after: String) = line.substringAfter(after).trim().split("x")
                    .takeIf { it.size == 2 }?.let { Point(it[0].toInt(), it[1].toInt()) }
                if (line.startsWith("Physical size:")) physical = parsePx("Physical size:")
                if (line.startsWith("Override size:")) override = parsePx("Override size:")
            }
        }
        physical?.let { Pair(it, override ?: it) }
    } catch (_: Exception) { null }

    companion object {
        // Read-only, for device info; any failure falls back to "" so a removed API only blanks the field
        @SuppressLint("PrivateApi")
        private fun systemProperty(key: String): String = try {
            val clazz = Class.forName("android.os.SystemProperties")
            clazz.getMethod("get", String::class.java, String::class.java)
                .invoke(null, key, "") as String
        } catch (_: Exception) { "" }

        private fun queryGpuRenderer(): String? = try {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(display, version, 0, version, 1)

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE,
                EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            val context = EGL14.eglCreateContext(display, configs[0]!!, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)

            val surfaceAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            val surface = EGL14.eglCreatePbufferSurface(display, configs[0]!!, surfaceAttribs, 0)

            EGL14.eglMakeCurrent(display, surface, surface, context)
            val renderer = GLES10.glGetString(GLES10.GL_RENDERER)

            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)

            renderer?.takeIf { it.isNotBlank() }
        } catch (_: Exception) { null }
    }
}

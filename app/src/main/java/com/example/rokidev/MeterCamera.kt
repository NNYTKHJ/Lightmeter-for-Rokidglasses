package com.example.rokidev

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.TextureView

/**
 * One-shot meter. The camera is opened by [measure], runs until [MeterSampler] has a
 * median EV, then closes again, so nothing draws power between readings.
 */
class MeterCamera(
    private val activity: Activity,
    private val surfaceView: TextureView,
    private val onStatus: (Int) -> Unit,
    private val onReading: (Reading) -> Unit
) : TextureView.SurfaceTextureListener {
    data class Reading(val ev100: Double, val aperture: Double, val iso: Int, val seconds: Double)

    private companion object {
        /** Camera open plus AE settle can take a while on a cold start. */
        const val OPEN_GRACE_MS = 2500L
        const val TAG = "MeterCamera"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val manager = activity.getSystemService(CameraManager::class.java)
    private val sampler = MeterSampler()
    /** The shape of the AE region for the run in progress; see [MeteringArea]. */
    private var meteringFraction = MeteringArea.AVERAGE_FRACTION
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var surface: Surface? = null
    private var measuring = false
    private var generation = 0
    private var pendingOpen = false

    private val timeout = Runnable {
        if (!measuring) return@Runnable
        Log.w(TAG, "Metering timed out")
        onStatus(if (sampler.expired(SystemClock.elapsedRealtime())) sampler.failure else R.string.ae_searching)
        stop()
    }

    init {
        surfaceView.surfaceTextureListener = this
    }

    /**
     * Starts a metering run over the [mode]'s share of the frame. A run already in
     * progress is left alone, so a tap that only changes the mode never restarts the camera.
     */
    internal fun measure(mode: MeteringMode) {
        if (measuring) return
        meteringFraction = MeteringArea.fraction(mode)
        if (activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            onStatus(R.string.permission_needed)
            return
        }
        measuring = true
        sampler.start(SystemClock.elapsedRealtime())
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, OPEN_GRACE_MS + MeterSampler.TIMEOUT_MS)
        onStatus(R.string.camera_warming)
        if (surfaceView.isAvailable) open() else pendingOpen = true
    }

    fun stop() {
        measuring = false
        pendingOpen = false
        handler.removeCallbacks(timeout)
        close()
    }

    private fun close() {
        generation++
        session?.close()
        session = null
        device?.close()
        device = null
        surface?.release()
        surface = null
    }

    private fun fail(message: Int, error: Exception? = null) {
        Log.e(TAG, activity.getString(message), error)
        stop()
        onStatus(message)
    }

    private fun open() {
        if (!measuring || device != null || !surfaceView.isAvailable) return
        try {
            val ids = manager.cameraIdList
            val id = ids.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull()
            if (id == null) {
                fail(R.string.no_camera)
                return
            }
            val info = manager.getCameraCharacteristics(id)
            val sizes = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?.getOutputSizes(SurfaceTexture::class.java)
            if (sizes.isNullOrEmpty()) {
                fail(R.string.camera_setup_failed)
                return
            }
            val size = chooseBufferSize(sizes.toList())
            surfaceView.surfaceTexture?.setDefaultBufferSize(size.width, size.height)
            val token = ++generation
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (token != generation || !measuring) {
                        camera.close()
                        return
                    }
                    device = camera
                    configure(camera, token, info, size)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (token == generation && measuring) fail(R.string.camera_disconnected)
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (token == generation && measuring) {
                        Log.e(TAG, "CameraDevice error=$error")
                        fail(R.string.camera_error)
                    }
                }
            }, handler)
        } catch (error: CameraAccessException) {
            fail(R.string.camera_error, error)
        } catch (error: SecurityException) {
            fail(R.string.permission_needed, error)
        } catch (error:IllegalArgumentException) {
            fail(R.string.camera_setup_failed, error)
        }
    }

    private fun configure(camera: CameraDevice, token: Int, info: CameraCharacteristics, size: Size) {
        val texture = surfaceView.surfaceTexture ?: run {
            fail(R.string.camera_setup_failed)
            return
        }
        val output = Surface(texture)
        surface = output
        try {
            camera.createCaptureSession(listOf(output), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configured: CameraCaptureSession) {
                    if (token != generation || !measuring) {
                        configured.close()
                        return
                    }
                    session = configured
                    try {
                        val request = buildRequest(camera, info, size, output)
                        sampler.start(SystemClock.elapsedRealtime())
                        configured.setRepeatingRequest(request, callback(token), handler)
                    } catch (error: Exception) {
                        when (error) {
                            is CameraAccessException -> fail(R.string.camera_error, error)
                            is SecurityException -> fail(R.string.permission_needed, error)
                            else -> fail(R.string.camera_setup_failed, error)
                        }
                    }
                }

                override fun onConfigureFailed(configured: CameraCaptureSession) {
                    configured.close()
                    if (token == generation && measuring) fail(R.string.camera_setup_failed)
                }
            }, handler)
        } catch (error: CameraAccessException) {
            fail(R.string.camera_error, error)
        } catch (error: IllegalArgumentException) {
            fail(R.string.camera_setup_failed, error)
        }
    }

    /**
     * Plain auto exposure aimed at the middle of the frame: no face bias, no exposure
     * compensation, a steady frame rate, and focus parked (the lens is fixed anyway).
     */
    private fun buildRequest(
        camera: CameraDevice,
        info: CameraCharacteristics,
        size: Size,
        output: Surface
    ): CaptureRequest {
        return camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(output)
            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 0)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, CaptureRequest.STATISTICS_FACE_DETECT_MODE_OFF)
            val ranges = info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.map { it.lower to it.upper }.orEmpty()
            chooseFpsRange(ranges)?.let { (low, high) ->
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(low, high))
            }
            val maxRegions = info.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0
            if (maxRegions > 0) {
                val area = MeteringArea.centered(size.width, size.height, meteringFraction)
                set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(MeteringRectangle(
                    area.left, area.top, area.width, area.height, 1
                )))
            }
        }.build()
    }

    private fun callback(token: Int) = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            if (token != generation || !measuring) return
            val now = SystemClock.elapsedRealtime()
            val aperture = result.get(CaptureResult.LENS_APERTURE)?.toDouble()?.takeIf { it.isFinite() && it > 0 }
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
            val exposure = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            if (aperture == null || iso == null || iso <= 0 || exposure == null || exposure <= 0) {
                sampler.offer(now, null, missingMetadata = true)
                return
            }
            val ae = result.get(CaptureResult.CONTROL_AE_STATE)
            if (ae != CaptureResult.CONTROL_AE_STATE_CONVERGED && ae != CaptureResult.CONTROL_AE_STATE_LOCKED) {
                return
            }
            val seconds = exposure / 1_000_000_000.0
            val outcome = sampler.offer(now, ExposureMath.ev100(aperture, seconds, iso))
            if (outcome == MeterSampler.Outcome.COMPLETE) {
                val reading = Reading(sampler.result(), aperture, iso, seconds)
                stop()
                onReading(reading)
            }
        }

        override fun onCaptureFailed(
            session: CameraCaptureSession,
            request: CaptureRequest,
            failure: CaptureFailure
        ) {
            if (token == generation && measuring) Log.w(TAG, "Capture failed: ${failure.reason}")
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (pendingOpen) {
            pendingOpen = false
            open()
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (measuring) fail(R.string.camera_setup_failed)
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}

/** Smallest stream that is still big enough for the AE statistics to be trustworthy. */
internal fun chooseBufferSize(sizes: List<Size>): Size =
    sizes.filter { it.width <= 1280 && it.height <= 1280 && it.width >= 640 && it.height >= 480 }
        .minByOrNull { it.width.toLong() * it.height }
        ?: sizes.filter { it.width <= 1280 && it.height <= 1280 }.minByOrNull { it.width.toLong() * it.height }
        ?: sizes.minBy { it.width.toLong() * it.height }

/** Prefers a fixed frame rate near 15–30 fps; falls back to the narrowest range. */
internal fun chooseFpsRange(ranges: List<Pair<Int, Int>>): Pair<Int, Int>? {
    val fixed = ranges.filter { it.first == it.second && it.first in 15..30 }
    if (fixed.isNotEmpty()) return fixed.minBy { kotlin.math.abs(it.first - 30) }
    return ranges.minByOrNull { it.second - it.first }
}

package com.inscode.zerotap.agent.tools.capabilities

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import androidx.core.content.ContextCompat
import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.CompanionToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import timber.log.Timber
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Registers the "camera_capture" tool when the CAMERA permission is granted.
 *
 * Uses the Camera2 API to capture a single JPEG frame without a preview surface.
 */
object CameraCapability {

    private const val TOOL_NAME = "camera_capture"

    fun allTools(context: Context): List<CompanionTool> = listOf(
        CompanionTool(
            name = TOOL_NAME,
            description = "Take a photo using the device camera and return it as base64 JPEG",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("facing") {
                        put("type", "string")
                        put("description", "Camera to use: 'front' or 'back'")
                        put("default", "back")
                    }
                    putJsonObject("quality") {
                        put("type", "integer")
                        put("description", "JPEG quality (30-100)")
                        put("default", 70)
                    }
                }
            },
            category = "media",
            execute = { args -> capturePhoto(context, args) },
        )
    )

    fun registerIfPermitted(context: Context, registry: CompanionToolRegistry) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) return
        allTools(context).forEach { registry.register(it) }
    }

    fun unregister(registry: CompanionToolRegistry) {
        registry.unregister(TOOL_NAME)
    }

    private suspend fun capturePhoto(context: Context, args: JsonObject): CompanionToolResult {
        val facing = args["facing"]?.jsonPrimitive?.content ?: "back"
        val quality = (args["quality"]?.jsonPrimitive?.intOrNull ?: 70).coerceIn(30, 100)
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val lensFacing = if (facing == "front") {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING) == lensFacing
        } ?: return CompanionToolResult(success = false, error = "No $facing camera found")
        val handlerThread = HandlerThread("CameraCapture").apply { start() }
        val handler = Handler(handlerThread.looper)
        return try {
            val jpegBytes = captureJpeg(cameraManager, cameraId, quality, handler)
            val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            CompanionToolResult(success = true, result = base64)
        } catch (e: Exception) {
            Timber.e(e, "Camera capture failed")
            CompanionToolResult(success = false, error = "Camera capture failed: ${e.message}")
        } finally {
            handlerThread.quitSafely()
        }
    }

    @Suppress("MissingPermission") // Permission is checked in registerIfPermitted
    private suspend fun captureJpeg(
        cameraManager: CameraManager,
        cameraId: String,
        quality: Int,
        handler: Handler,
    ): ByteArray {
        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: error("Cannot get stream configuration map")
        val jpegSizes = map.getOutputSizes(ImageFormat.JPEG)
        // Pick a medium resolution to avoid excessively large images.
        val size = jpegSizes.sortedByDescending { it.width * it.height }
            .firstOrNull { it.width * it.height <= 2_000_000 }
            ?: jpegSizes.last()
        val imageReader = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 1)
        val camera = openCamera(cameraManager, cameraId, handler)
        try {
            val session = createCaptureSession(camera, imageReader, handler)
            return captureImage(camera, session, imageReader, handler)
        } finally {
            camera.close()
            imageReader.close()
        }
    }

    @Suppress("MissingPermission")
    private suspend fun openCamera(
        manager: CameraManager,
        cameraId: String,
        handler: Handler,
    ): CameraDevice = suspendCoroutine { cont ->
        manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) = cont.resume(camera)
            override fun onDisconnected(camera: CameraDevice) {
                camera.close()
                cont.resumeWithException(RuntimeException("Camera disconnected"))
            }
            override fun onError(camera: CameraDevice, error: Int) {
                camera.close()
                cont.resumeWithException(RuntimeException("Camera open error: $error"))
            }
        }, handler)
    }

    private suspend fun createCaptureSession(
        camera: CameraDevice,
        imageReader: ImageReader,
        handler: Handler,
    ): CameraCaptureSession = suspendCoroutine { cont ->
        @Suppress("DEPRECATION")
        camera.createCaptureSession(
            listOf(imageReader.surface),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) = cont.resume(session)
                override fun onConfigureFailed(session: CameraCaptureSession) {
                    cont.resumeWithException(RuntimeException("Capture session configuration failed"))
                }
            },
            handler,
        )
    }

    private suspend fun captureImage(
        camera: CameraDevice,
        session: CameraCaptureSession,
        imageReader: ImageReader,
        handler: Handler,
    ): ByteArray = suspendCoroutine { cont ->
        imageReader.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: run {
                cont.resumeWithException(RuntimeException("No image captured"))
                return@setOnImageAvailableListener
            }
            try {
                val buffer = image.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                cont.resume(bytes)
            } finally {
                image.close()
            }
        }, handler)
        val captureRequest = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(imageReader.surface)
            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            set(CaptureRequest.JPEG_QUALITY, 70.toByte())
        }.build()
        session.capture(captureRequest, null, handler)
    }
}

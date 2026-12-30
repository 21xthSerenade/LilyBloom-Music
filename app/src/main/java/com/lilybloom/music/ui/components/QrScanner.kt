package com.lilybloom.music.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.lilybloom.music.R
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Shared QR scanner for Duel and Listen Together.
 *
 * Camera2 failures are reported through [onError] and shown in place;
 * they must never take the app down. Permission is requested only
 * while this composable is on screen.
 */
@Composable
fun QrScanner(
    onScanned: (String) -> Unit,
    modifier: Modifier = Modifier,
    onError: ((String) -> Unit)? = null,
    permissionText: String = stringResource(R.string.qr_scanner_camera_permission),
    pointCameraText: String = stringResource(R.string.qr_scanner_point_camera),
    unavailableText: String = stringResource(R.string.qr_scanner_unavailable),
    contentColor: Color = Color.White,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val currentOnScanned by rememberUpdatedState(onScanned)
    val currentOnError by rememberUpdatedState(onError)
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }

    val camera = remember(attempt) {
        QrCamera(
            context = context.applicationContext,
            onScanned = { value -> currentOnScanned(value) },
            onError = { message ->
                failure = message
                currentOnError?.invoke(message)
            },
        )
    }
    DisposableEffect(camera) {
        onDispose { camera.close() }
    }

    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            when {
                failure != null -> Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = unavailableText,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = {
                        failure = null
                        attempt += 1
                    }) {
                        Text(stringResource(R.string.retry))
                    }
                }
                granted -> AndroidView(
                    factory = { viewContext -> TextureView(viewContext) },
                    update = { view -> camera.attach(view) },
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = permissionText,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = pointCameraText,
            color = contentColor.copy(alpha = 0.76f),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private class QrCamera(
    private val context: Context,
    private val onScanned: (String) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val thread = HandlerThread("lilybloom-qr").apply { start() }
    private val handler = Handler(thread.looper)
    private val delivered = AtomicBoolean(false)
    private val failed = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val lock = Any()

    private var textureView: TextureView? = null
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var previewSize: Size? = null
    private var sensorOrientation = 0
    private var opening = false

    fun attach(view: TextureView) {
        synchronized(lock) {
            if (closed.get() || textureView === view) return
            textureView = view
        }
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                openCamera()
            }

            override fun onSurfaceTextureSizeChanged(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                configureTransform(width, height)
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                close()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        if (view.isAvailable) openCamera()
    }

    private fun fail(error: Throwable) {
        if (closed.get() || delivered.get()) return
        if (failed.compareAndSet(false, true)) {
            val message = error.message ?: error.javaClass.simpleName
            textureView?.post { if (!closed.get()) onError(message) }
                ?: handler.post { if (!closed.get()) onError(message) }
        }
        closeCameraOnly()
    }

    private fun openCamera() {
        synchronized(lock) {
            if (closed.get() || camera != null || opening) return
            opening = true
        }
        try {
            val manager = context.getSystemService(CameraManager::class.java)
                ?: throw IllegalStateException("Camera service unavailable")
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                runCatching {
                    manager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) ==
                        CameraCharacteristics.LENS_FACING_BACK
                }.getOrDefault(false)
            } ?: manager.cameraIdList.firstOrNull()
                ?: throw IllegalStateException("No camera available")
            val characteristics = manager.getCameraCharacteristics(cameraId)
            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val readerSize = chooseSize(map, ImageReader::class.java)
            val previewSize = chooseSize(map, SurfaceTexture::class.java)
            synchronized(lock) {
                this.previewSize = previewSize
                sensorOrientation = characteristics.get(
                    CameraCharacteristics.SENSOR_ORIENTATION,
                ) ?: 0
            }
            textureView?.let { configureTransform(it.width, it.height) }
            val imageReader = ImageReader.newInstance(
                readerSize.width,
                readerSize.height,
                ImageFormat.YUV_420_888,
                2,
            )
            synchronized(lock) { reader = imageReader }
            imageReader.setOnImageAvailableListener({ available ->
                val image = runCatching { available.acquireLatestImage() }.getOrNull()
                    ?: return@setOnImageAvailableListener
                try {
                    if (!closed.get() && !delivered.get()) {
                        decode(image)?.let { value ->
                            if (delivered.compareAndSet(false, true)) {
                                closeCameraOnly()
                                textureView?.post { if (!closed.get()) onScanned(value) }
                            }
                        }
                    }
                } catch (error: Throwable) {
                    // A malformed frame is skipped; it is not a scanner failure.
                } finally {
                    runCatching { image.close() }
                }
            }, handler)

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    synchronized(lock) {
                        opening = false
                        if (closed.get() || delivered.get()) {
                            runCatching { device.close() }
                            return
                        }
                        camera = device
                    }
                    try {
                        val view = textureView ?: throw IllegalStateException("Preview unavailable")
                        val texture = view.surfaceTexture
                            ?: throw IllegalStateException("Preview surface unavailable")
                        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
                        val preview = Surface(texture)
                        synchronized(lock) { previewSurface = preview }
                        device.createCaptureSession(
                            listOf(preview, imageReader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(captureSession: CameraCaptureSession) {
                                    if (closed.get() || delivered.get()) {
                                        runCatching { captureSession.close() }
                                        return
                                    }
                                    synchronized(lock) { session = captureSession }
                                    try {
                                        val request = device.createCaptureRequest(
                                            CameraDevice.TEMPLATE_PREVIEW,
                                        ).apply {
                                            addTarget(preview)
                                            addTarget(imageReader.surface)
                                            set(
                                                CaptureRequest.CONTROL_AF_MODE,
                                                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                            )
                                        }.build()
                                        captureSession.setRepeatingRequest(request, null, handler)
                                    } catch (error: Throwable) {
                                        fail(error)
                                    }
                                }

                                override fun onConfigureFailed(captureSession: CameraCaptureSession) {
                                    runCatching { captureSession.close() }
                                    fail(IllegalStateException("Camera preview could not start"))
                                }
                            },
                            handler,
                        )
                    } catch (error: Throwable) {
                        fail(error)
                    }
                }

                override fun onDisconnected(device: CameraDevice) {
                    synchronized(lock) {
                        opening = false
                        if (camera === device) camera = null
                    }
                    runCatching { device.close() }
                    if (!closed.get() && !delivered.get()) {
                        fail(IllegalStateException("Camera disconnected"))
                    }
                }

                override fun onError(device: CameraDevice, error: Int) {
                    synchronized(lock) {
                        opening = false
                        if (camera === device) camera = null
                    }
                    runCatching { device.close() }
                    fail(IllegalStateException("Camera error $error"))
                }
            }, handler)
        } catch (error: Throwable) {
            synchronized(lock) { opening = false }
            fail(error)
        }
    }

    /** Centre-crops the preview to the box without stretching the camera image. */
    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        val view = textureView ?: return
        val size = previewSize ?: return
        if (viewWidth <= 0 || viewHeight <= 0) return
        val rotated = sensorOrientation == 90 || sensorOrientation == 270
        val effectiveWidth = if (rotated) size.height else size.width
        val effectiveHeight = if (rotated) size.width else size.height
        val scale = maxOf(
            viewWidth.toFloat() / effectiveWidth,
            viewHeight.toFloat() / effectiveHeight,
        )
        val matrix = Matrix().apply {
            setScale(
                scale * effectiveWidth / viewWidth,
                scale * effectiveHeight / viewHeight,
                viewWidth / 2f,
                viewHeight / 2f,
            )
        }
        view.post { view.setTransform(matrix) }
    }

    private fun chooseSize(map: StreamConfigurationMap?, klass: Class<*>): Size {
        val sizes = runCatching { map?.getOutputSizes(klass)?.toList().orEmpty() }
            .getOrDefault(emptyList())
        if (sizes.isEmpty()) return Size(640, 480)
        return sizes
            .filter { it.width <= 1280 && it.height <= 720 }
            .minWithOrNull(
                compareBy<Size> { abs(it.width.toFloat() / it.height - 16f / 9f) }
                    .thenByDescending { it.width * it.height },
            )
            ?: sizes.minByOrNull { it.width * it.height }
            ?: Size(640, 480)
    }

    private fun decode(image: Image): String? = runCatching {
        val plane = image.planes.firstOrNull() ?: return@runCatching null
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return@runCatching null
        val buffer = plane.buffer.duplicate()
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride.coerceAtLeast(1)
        if (rowStride <= 0) return@runCatching null
        val bytes = ByteArray(width * height)
        val row = ByteArray(rowStride)
        for (y in 0 until height) {
            val rowStart = y * rowStride
            if (rowStart >= buffer.limit()) break
            buffer.position(rowStart)
            val available = minOf(rowStride, buffer.remaining())
            buffer.get(row, 0, available)
            if (pixelStride == 1) {
                System.arraycopy(row, 0, bytes, y * width, minOf(width, available))
            } else {
                for (x in 0 until width) {
                    val at = x * pixelStride
                    if (at < available) bytes[y * width + x] = row[at]
                }
            }
        }
        val source = PlanarYUVLuminanceSource(
            bytes,
            width,
            height,
            0,
            0,
            width,
            height,
            false,
        )
        val reader = MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    }.getOrNull()

    private fun closeCameraOnly() {
        val oldSession: CameraCaptureSession?
        val oldCamera: CameraDevice?
        val oldReader: ImageReader?
        val oldPreview: Surface?
        synchronized(lock) {
            oldSession = session
            oldCamera = camera
            oldReader = reader
            oldPreview = previewSurface
            session = null
            camera = null
            reader = null
            previewSurface = null
            opening = false
        }
        runCatching { oldSession?.stopRepeating() }
        runCatching { oldSession?.close() }
        runCatching { oldCamera?.close() }
        runCatching { oldReader?.close() }
        runCatching { oldPreview?.release() }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        closeCameraOnly()
        runCatching { thread.quitSafely() }
    }
}

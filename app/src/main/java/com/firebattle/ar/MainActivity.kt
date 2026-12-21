package com.firebattle.ar

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min
import kotlin.random.Random

class MainActivity : Activity() {
    private var cameraPreview: CameraPreview? = null
    private var markerOverlay: MarkerOverlay? = null
    private var radar: MiniRadar? = null
    private var scoreText: TextView? = null
    private var timerText: TextView? = null
    private var cameraText: TextView? = null
    private var shieldText: TextView? = null
    private var timer: CountDownTimer? = null
    private var score = 0
    private var remaining = ROUND_MS
    private var scanOn = false
    private var shieldOn = false
    private var pendingCamera = false
    private var finished = false

    companion object {
        private const val CAMERA_REQUEST = 410
        private const val ROUND_MS = 120_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideBars()
        showHome()
    }

    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraPreview?.openIfReady()
        }
    }

    override fun onPause() {
        cameraPreview?.closeCamera()
        super.onPause()
    }

    override fun onDestroy() {
        timer?.cancel()
        cameraPreview?.closeCamera()
        super.onDestroy()
    }

    private fun hideBars() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun panel(fill: Int, edge: Int, radius: Int = 14): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), edge)
        }

    private fun text(value: String, size: Float, color: Int = Color.WHITE): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
        }

    private fun homeButton(value: String, edge: Int, action: () -> Unit): TextView =
        TextView(this).apply {
            text = value
            textSize = 13f
            letterSpacing = 0.05f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = panel(Color.rgb(13, 25, 39), edge, 15)
            isClickable = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { action() }
        }

    private fun showHome() {
        timer?.cancel()
        cameraPreview?.closeCamera()
        cameraPreview = null
        markerOverlay = null
        val page = FrameLayout(this).apply { setBackgroundColor(Color.rgb(5, 10, 18)) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        content.addView(text("FIRE BATTLE", 34f))
        content.addView(text("AR EXPLORATION  •  2 JOUEURS MAX.", 12f, Color.rgb(75, 225, 215)))
        content.addView(text("Explore ton environnement et récupère les balises holographiques.", 14f, Color.LTGRAY))
        content.addView(homeButton("DÉMARRER • MODE CAMÉRA", Color.rgb(40, 205, 190)) {
            startArena()
        }, LinearLayout.LayoutParams(dp(310), dp(54)).apply { topMargin = dp(22) })
        content.addView(homeButton("MODE 2 JOUEURS • EN PRÉPARATION", Color.rgb(235, 160, 55)) {
            AlertDialog.Builder(this)
                .setTitle("Mode duo")
                .setMessage("La connexion entre deux téléphones n'est pas encore programmée.")
                .setPositiveButton("OK", null).show()
        }, LinearLayout.LayoutParams(dp(310), dp(50)).apply { topMargin = dp(10) })
        content.addView(text("Prototype caméra : balises superposées à l'image. Le suivi spatial AR et le réseau restent à développer.", 10f, Color.LTGRAY))
        page.addView(content, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        setContentView(page)
    }

    private fun startArena() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingCamera = true
            requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQUEST)
            return
        }
        buildArena()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_REQUEST && pendingCamera) {
            pendingCamera = false
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                buildArena()
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Autorisation caméra")
                    .setMessage("La caméra est nécessaire pour afficher ton environnement dans le jeu.")
                    .setPositiveButton("Réessayer") { _, _ -> startArena() }
                    .setNegativeButton("Retour") { _, _ -> showHome() }
                    .show()
            }
        }
    }

    private fun buildArena() {
        timer?.cancel()
        score = 0
        remaining = ROUND_MS
        finished = false
        scanOn = false
        shieldOn = false

        val page = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val preview = CameraPreview(this) { state ->
            runOnUiThread { cameraText?.text = "CAMÉRA\n$state" }
        }
        cameraPreview = preview
        page.addView(preview, FrameLayout.LayoutParams(-1, -1))

        val markers = MarkerOverlay(this) {
            if (!finished) {
                score += 1
                scoreText?.text = "SCORE\n" + score.toString().padStart(3, '0')
                Toast.makeText(this, "Balise récupérée !", Toast.LENGTH_SHORT).show()
            }
        }
        markerOverlay = markers
        page.addView(markers, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = panel(Color.argb(215, 5, 14, 25), Color.argb(180, 50, 180, 185), 15)
        }
        top.addView(text("FIRE BATTLE\nAR EXPLORATION", 10f), LinearLayout.LayoutParams(0, dp(46), 1f))
        cameraText = stat("CAMÉRA", "OUVERTURE", Color.rgb(75, 225, 215))
        scoreText = stat("SCORE", "000", Color.rgb(100, 185, 255))
        timerText = stat("MANCHE", "02:00", Color.rgb(255, 190, 75))
        top.addView(cameraText, LinearLayout.LayoutParams(dp(86), dp(46)).apply { marginEnd = dp(5) })
        top.addView(scoreText, LinearLayout.LayoutParams(dp(68), dp(46)).apply { marginEnd = dp(5) })
        top.addView(timerText, LinearLayout.LayoutParams(dp(72), dp(46)).apply { marginEnd = dp(5) })
        top.addView(actionChip("Ⅱ", "PAUSE", Color.rgb(190, 90, 80)) { pauseGame() },
            LinearLayout.LayoutParams(dp(56), dp(46)))
        page.addView(top, FrameLayout.LayoutParams(-1, dp(58), Gravity.TOP).apply {
            setMargins(dp(8), dp(7), dp(8), 0)
        })

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(5), dp(7), dp(5))
            background = panel(Color.argb(205, 5, 14, 25), Color.argb(160, 50, 160, 175), 17)
        }
        bottom.addView(VirtualPad(this) { x, y -> radar?.setDirection(x, y) },
            LinearLayout.LayoutParams(dp(94), dp(94)))
        radar = MiniRadar(this)
        bottom.addView(radar, LinearLayout.LayoutParams(dp(72), dp(72)).apply {
            marginStart = dp(6); marginEnd = dp(6)
        })
        bottom.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bottom.addView(actionTile("◉", "SCANNER", Color.rgb(35, 190, 205)) {
            scanOn = !scanOn
            markers.setScan(scanOn)
            Toast.makeText(this, if (scanOn) "Scanner activé" else "Scanner en veille", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(dp(66), dp(78)).apply { marginEnd = dp(5) })
        bottom.addView(actionTile("◇", "BOUCLIER", Color.rgb(50, 175, 110)) {
            shieldOn = !shieldOn
            shieldText?.text = if (shieldOn) "BOUCLIER : ACTIF" else "BOUCLIER : PRÊT"
            Toast.makeText(this, if (shieldOn) "Bouclier virtuel activé" else "Bouclier désactivé", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(dp(66), dp(78)).apply { marginEnd = dp(5) })
        bottom.addView(actionTile("+", "BALISE", Color.rgb(215, 155, 55)) {
            markers.addBeacon()
        }, LinearLayout.LayoutParams(dp(66), dp(78)))
        page.addView(bottom, FrameLayout.LayoutParams(-1, dp(106), Gravity.BOTTOM).apply {
            setMargins(dp(8), 0, dp(8), dp(7))
        })

        shieldText = text("BOUCLIER : PRÊT", 10f, Color.rgb(120, 255, 175)).apply {
            background = panel(Color.argb(200, 5, 26, 20), Color.rgb(50, 175, 110), 10)
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        page.addView(shieldText, FrameLayout.LayoutParams(-2, dp(28), Gravity.TOP or Gravity.RIGHT).apply {
            topMargin = dp(73); rightMargin = dp(10)
        })
        page.addView(text("TOUCHE LES BALISES • EXPLORE EN RESTANT ATTENTIF À TON ENVIRONNEMENT", 9f).apply {
            background = panel(Color.argb(175, 5, 14, 25), Color.argb(130, 50, 180, 185), 8)
            setPadding(dp(7), dp(4), dp(7), dp(4))
        }, FrameLayout.LayoutParams(-2, dp(25), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(118)
        })

        setContentView(page)
        markers.setScan(false)
        startTimer(ROUND_MS)
        preview.openIfReady()
    }

    private fun stat(title: String, value: String, accent: Int): TextView =
        text("$title\n$value", 10f, accent).apply {
            background = panel(Color.argb(225, 13, 27, 42), accent, 9)
        }

    private fun actionChip(icon: String, name: String, accent: Int, action: () -> Unit): TextView =
        text("$icon\n$name", 10f).apply {
            background = panel(Color.argb(225, 20, 25, 35), accent, 9)
            isClickable = true
            setOnClickListener { action() }
        }

    private fun actionTile(icon: String, name: String, accent: Int, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = panel(Color.argb(235, 12, 24, 38), accent, 13)
            isClickable = true
            setPadding(dp(2), dp(4), dp(2), dp(4))
            addView(text(icon, 24f, accent), LinearLayout.LayoutParams(-1, 0, 1f))
            addView(text(name, 9f), LinearLayout.LayoutParams(-1, dp(20)))
            setOnClickListener { action() }
        }

    private fun pauseGame() {
        timer?.cancel()
        AlertDialog.Builder(this)
            .setTitle("PARTIE EN PAUSE")
            .setMessage("Score : $score")
            .setCancelable(false)
            .setPositiveButton("REPRENDRE") { _, _ -> startTimer(remaining) }
            .setNegativeButton("MENU") { _, _ -> showHome() }
            .show()
    }

    private fun startTimer(duration: Long) {
        timer?.cancel()
        timer = object : CountDownTimer(duration, 250) {
            override fun onTick(ms: Long) {
                remaining = ms
                timerText?.text = "MANCHE\n" + String.format("%02d:%02d", ms / 60_000, (ms % 60_000) / 1_000)
            }
            override fun onFinish() {
                remaining = 0
                finished = true
                timerText?.text = "MANCHE\n00:00"
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("FIN DE LA MANCHE")
                    .setMessage("Balises récupérées : $score")
                    .setCancelable(false)
                    .setPositiveButton("REJOUER") { _, _ -> buildArena() }
                    .setNegativeButton("MENU") { _, _ -> showHome() }
                    .show()
            }
        }.start()
    }

    private inner class CameraPreview(
        context: Context,
        private val report: (String) -> Unit
    ) : TextureView(context), TextureView.SurfaceTextureListener {
        private var device: CameraDevice? = null
        private var session: CameraCaptureSession? = null
        private var previewSurface: Surface? = null
        private var opening = false
        private var activeCameraId: String? = null

        init {
            surfaceTextureListener = this
            setBackgroundColor(Color.BLACK)
        }

        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            openIfReady()
        }
        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            startPreview()
        }
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            closeCamera()
            return true
        }
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

        @SuppressLint("MissingPermission")
        fun openIfReady() {
            if (!isAvailable || device != null || opening) return
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
            try {
                val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                activeCameraId = manager.cameraIdList.firstOrNull { id ->
                    manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                        CameraCharacteristics.LENS_FACING_BACK
                } ?: manager.cameraIdList.firstOrNull()
                val id = activeCameraId
                if (id == null) {
                    report("INDISPONIBLE")
                    return
                }
                opening = true
                manager.openCamera(id, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        opening = false
                        device = camera
                        report("ACTIVE")
                        startPreview()
                    }
                    override fun onDisconnected(camera: CameraDevice) {
                        opening = false
                        camera.close()
                        if (device === camera) device = null
                        report("INDISPONIBLE")
                    }
                    override fun onError(camera: CameraDevice, error: Int) {
                        opening = false
                        camera.close()
                        if (device === camera) device = null
                        report("INDISPONIBLE")
                    }
                }, Handler(Looper.getMainLooper()))
            } catch (_: Exception) {
                opening = false
                report("INDISPONIBLE")
            }
        }

        private fun startPreview() {
            val active = device ?: return
            val texture = surfaceTexture ?: return
            try {
                val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = activeCameraId ?: return
                val size = manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    ?.getOutputSizes(SurfaceTexture::class.java)
                    ?.maxByOrNull { it.width * it.height }
                texture.setDefaultBufferSize(size?.width ?: 1280, size?.height ?: 720)
                session?.close()
                previewSurface?.release()
                val surface = Surface(texture)
                previewSurface = surface
                val request = active.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(surface)
                    set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }.build()
                active.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(value: CameraCaptureSession) {
                        if (device !== active) {
                            value.close()
                            return
                        }
                        session = value
                        try {
                            value.setRepeatingRequest(request, null, Handler(Looper.getMainLooper()))
                        } catch (_: Exception) {
                            report("INDISPONIBLE")
                        }
                    }
                    override fun onConfigureFailed(value: CameraCaptureSession) {
                        value.close()
                        report("INDISPONIBLE")
                    }
                }, Handler(Looper.getMainLooper()))
            } catch (_: Exception) {
                report("INDISPONIBLE")
            }
        }

        fun closeCamera() {
            try { session?.stopRepeating() } catch (_: Exception) { }
            try { session?.close() } catch (_: Exception) { }
            session = null
            try { device?.close() } catch (_: Exception) { }
            device = null
            try { previewSurface?.release() } catch (_: Exception) { }
            previewSurface = null
            opening = false
        }
    }

    private inner class MarkerOverlay(context: Context, private val collect: () -> Unit) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val markers = mutableListOf<Pair<Float, Float>>()
        private val random = Random(System.nanoTime())
        private var scan = false

        init { repeat(5) { addRandom() } }

        private fun addRandom() {
            markers.add(Pair(0.16f + random.nextFloat() * 0.68f, 0.24f + random.nextFloat() * 0.46f))
        }

        fun setScan(value: Boolean) {
            scan = value
            invalidate()
        }

        fun addBeacon() {
            addRandom()
            invalidate()
            Toast.makeText(this@MainActivity, "Balise virtuelle ajoutée", Toast.LENGTH_SHORT).show()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val density = resources.displayMetrics.density
            markers.forEachIndexed { index, marker ->
                val x = marker.first * width
                val y = marker.second * height
                val radius = if (scan) 25f * density else 17f * density
                paint.style = Paint.Style.FILL
                paint.color = if (scan) Color.argb(55, 40, 250, 220) else Color.argb(24, 40, 220, 220)
                canvas.drawCircle(x, y, radius * 1.8f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f * density
                paint.color = if (scan) Color.rgb(70, 255, 220) else Color.argb(170, 70, 220, 220)
                canvas.drawCircle(x, y, radius, paint)
                canvas.drawCircle(x, y, radius * 0.55f, paint)
                paint.style = Paint.Style.FILL
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = 15f * density
                paint.color = Color.WHITE
                canvas.drawText("✦", x, y + 5f * density, paint)
                if (scan) {
                    paint.textSize = 9f * density
                    paint.color = Color.rgb(140, 255, 230)
                    canvas.drawText("BALISE " + (index + 1), x, y + radius + 14f * density, paint)
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action != MotionEvent.ACTION_DOWN) return true
            val hitRadius = 45f * resources.displayMetrics.density
            val hit = markers.indexOfFirst { marker ->
                val dx = event.x - marker.first * width
                val dy = event.y - marker.second * height
                dx * dx + dy * dy <= hitRadius * hitRadius
            }
            if (hit < 0) return false
            markers.removeAt(hit)
            collect()
            postDelayed({
                addRandom()
                invalidate()
            }, 700)
            invalidate()
            return true
        }
    }

    private class VirtualPad(context: Context, private val move: (Float, Float) -> Unit) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var xValue = 0f
        private var yValue = 0f

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = min(width, height) * 0.43f
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(190, 8, 25, 40)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f
            paint.color = Color.rgb(45, 190, 205)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.strokeWidth = 1f
            paint.color = Color.argb(130, 130, 200, 210)
            canvas.drawLine(cx - radius * 0.65f, cy, cx + radius * 0.65f, cy, paint)
            canvas.drawLine(cx, cy - radius * 0.65f, cx, cy + radius * 0.65f, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(40, 160, 185)
            canvas.drawCircle(cx + xValue * radius * 0.5f, cy + yValue * radius * 0.5f, radius * 0.32f, paint)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 8f * resources.displayMetrics.density
            paint.color = Color.WHITE
            canvas.drawText("EXPLORER", cx, height - 1f, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val cx = width / 2f
            val cy = height / 2f
            val radius = min(width, height) * 0.38f
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    xValue = ((event.x - cx) / radius).coerceIn(-1f, 1f)
                    yValue = ((event.y - cy) / radius).coerceIn(-1f, 1f)
                    move(xValue, yValue)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    xValue = 0f
                    yValue = 0f
                    move(0f, 0f)
                    invalidate()
                    return true
                }
            }
            return true
        }
    }

    private class MiniRadar(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var xValue = 0f
        private var yValue = 0f

        fun setDirection(x: Float, y: Float) {
            xValue = x
            yValue = y
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val radius = min(width, height) * 0.43f
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(220, 8, 20, 32)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f
            paint.color = Color.rgb(55, 150, 165)
            canvas.drawCircle(cx, cy, radius, paint)
            canvas.drawCircle(cx, cy, radius * 0.58f, paint)
            canvas.drawLine(cx - radius, cy, cx + radius, cy, paint)
            canvas.drawLine(cx, cy - radius, cx, cy + radius, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(110, 255, 180)
            canvas.drawCircle(cx + xValue * radius * 0.55f, cy + yValue * radius * 0.55f, 4f, paint)
            paint.color = Color.rgb(255, 190, 65)
            canvas.drawCircle(cx - radius * 0.4f, cy - radius * 0.25f, 3f, paint)
        }
    }
}

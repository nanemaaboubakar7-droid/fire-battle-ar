package com.firebattle.ar

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.*
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.util.Size
import android.graphics.Matrix
import kotlin.math.max
import kotlin.math.abs
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.os.CountDownTimer
import kotlin.random.Random
import java.net.ServerSocket
import java.net.Socket
import java.net.NetworkInterface

class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var preview: TextureView
    private var camera: CameraDevice? = null
    private var previewSize: Size? = null
    private var cameraSensorOrientation = 0
    private var cameraLensFacing = CameraCharacteristics.LENS_FACING_BACK
    private var session: CameraCaptureSession? = null
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var roundTimer: CountDownTimer? = null
    private lateinit var hud: TextView
    private lateinit var clock: TextView
    private lateinit var overlay: HoloOverlay
    private var score = 0
    private var seconds = 120
    private var roundOver = false
    private val requestCamera = 41
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var peerSocket: Socket? = null
    @Volatile private var networkStatus = "HORS LIGNE"
    @Volatile private var networkWriter: java.io.BufferedWriter? = null
    @Volatile private var remoteScore = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = 5894 or 1024 or 512
        showHome()
    }

    private fun panel(color: Int, radius: Float = 16f) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        setStroke(2, Color.argb(170, 50, 205, 255))
    }

    private fun text(value: String, size: Float, color: Int = Color.WHITE) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        }

    private fun button(value: String, action: () -> Unit) = TextView(this).apply {
        text = value; textSize = 14f; setTextColor(Color.WHITE)
        gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        background = panel(Color.argb(220, 5, 23, 48), 24f)
        setPadding(18, 12, 18, 12); setOnClickListener { action() }
    }

    private fun showHome() {
        stopCamera()
        root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(4, 10, 22)) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(24, 20, 24, 20)
            background = panel(Color.argb(235, 8, 20, 40), 28f)
        }
        box.addView(text("FIRE BATTLE", 34f))
        box.addView(text("HOLOGRAM ARENA  •  2 JOUEURS MAX", 13f, Color.CYAN))
        box.addView(text("CAMÉRA + MARQUEURS HOLOGRAPHIQUES", 12f, Color.LTGRAY))
        box.addView(button("OUVRIR LA CAMÉRA") { beginCameraGame() },
            LinearLayout.LayoutParams(270, 54).apply { topMargin = 20 })
        box.addView(button("CRÉER UNE PARTIE WI-FI") { hostLocalGame() },
            LinearLayout.LayoutParams(270, 50).apply { topMargin = 10 })
        box.addView(button("REJOINDRE UN AMI") { joinLocalGame() },
            LinearLayout.LayoutParams(270, 50).apply { topMargin = 8 })
        box.addView(text("Point d’accès Android • 2 joueurs • 2 minutes", 11f, Color.GRAY))
        root.addView(box, FrameLayout.LayoutParams(420, -2, Gravity.CENTER))
        setContentView(root)
    }


    private fun hostLocalGame() {
        closeNetwork()
        val ip = localWifiIp()
        val info = if (ip == null) "Connecte d'abord ce téléphone au Wi-Fi ou active son point d'accès." else
            "1. Active le point d'accès Wi-Fi dans Android.\n2. Connecte le deuxième téléphone.\n3. Donne-lui cette adresse : $ip\n\nPort : 45454"
        android.app.AlertDialog.Builder(this)
            .setTitle("HÉBERGER LA PARTIE")
            .setMessage(info)
            .setPositiveButton("DÉMARRER L’HÔTE") { _, _ -> startLocalServer() }
            .setNegativeButton("FERMER", null).show()
    }

    private fun startLocalServer() {
        Thread {
            try {
                val server = ServerSocket(45454)
                serverSocket = server
                runOnUiThread { Toast.makeText(this, "Hôte prêt • port 45454", Toast.LENGTH_LONG).show() }
                val client = server.accept()
                peerSocket = client
                val input = client.getInputStream().bufferedReader()
                val output = client.getOutputStream().bufferedWriter()
                val hello = input.readLine()
                if (hello == "FIRE_BATTLE_HELLO") {
                    output.write("FIRE_BATTLE_OK\n"); output.flush()
                    networkStatus = "JOUEUR CONNECTÉ"
                    networkWriter = output
                    Thread { listenForNetworkMessages(input) }.start()
                    runOnUiThread { Toast.makeText(this, "Deuxième téléphone connecté !", Toast.LENGTH_LONG).show() }
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Connexion hôte interrompue : ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun joinLocalGame() {
        val field = EditText(this).apply { hint = "Adresse IP de l’hôte"; setSingleLine(true) }
        android.app.AlertDialog.Builder(this)
            .setTitle("REJOINDRE LA PARTIE")
            .setMessage("Connecte ce téléphone au point d’accès de l’hôte, puis saisis son adresse IP locale.")
            .setView(field)
            .setPositiveButton("SE CONNECTER") { _, _ -> connectToHost(field.text.toString().trim()) }
            .setNegativeButton("ANNULER", null).show()
    }

    private fun connectToHost(ip: String) {
        Thread {
            try {
                val socket = Socket(ip, 45454)
                peerSocket = socket
                val output = socket.getOutputStream().bufferedWriter()
                val input = socket.getInputStream().bufferedReader()
                output.write("FIRE_BATTLE_HELLO\n"); output.flush()
                if (input.readLine() == "FIRE_BATTLE_OK") {
                    networkStatus = "CONNECTÉ À L’HÔTE"
                    networkWriter = output
                    Thread { listenForNetworkMessages(input) }.start()
                    runOnUiThread { Toast.makeText(this, "Connexion Wi-Fi réussie !", Toast.LENGTH_LONG).show() }
                } else socket.close()
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Échec : vérifie le Wi-Fi et l'adresse IP. ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }


    private fun sendNetworkMessage(message: String) {
        Thread {
            try {
                synchronized(this) {
                    networkWriter?.apply { write(message); newLine(); flush() }
                }
            } catch (_: Exception) { networkStatus = "CONNEXION PERDUE" }
        }.start()
    }

    private fun listenForNetworkMessages(reader: java.io.BufferedReader) {
        try {
            while (true) {
                val line = reader.readLine() ?: break
                if (line.startsWith("SCAN:")) {
                    remoteScore = line.substringAfter("SCAN:").toIntOrNull() ?: remoteScore
                    runOnUiThread {
                        if (::hud.isInitialized) hud.text = "VOUS : $score   •   ADVERSAIRE : $remoteScore"
                    }
                }
            }
        } catch (_: Exception) {
            networkStatus = "CONNEXION PERDUE"
            runOnUiThread { Toast.makeText(this, "Connexion avec l'autre téléphone interrompue.", Toast.LENGTH_LONG).show() }
        }
    }

    private fun localWifiIp(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val addresses = interfaces.nextElement().inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (!address.isLoopbackAddress && address is java.net.Inet4Address && address.isSiteLocalAddress) return address.hostAddress
                }
            }
            null
        } catch (_: Exception) { null }
    }

    private fun closeNetwork() {
        try { peerSocket?.close(); serverSocket?.close() } catch (_: Exception) {}
        peerSocket = null; serverSocket = null; networkWriter = null; networkStatus = "HORS LIGNE"; remoteScore = 0
    }

    private fun beginCameraGame() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), requestCamera)
            return
        }
        buildCameraGame()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == requestCamera && results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED) buildCameraGame()
        else Toast.makeText(this, "Autorise la caméra pour jouer.", Toast.LENGTH_LONG).show()
    }

    private fun buildCameraGame() {
        stopCamera()
        score = 0; seconds = 120; roundOver = false
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = TextureView(this)
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))
        overlay = HoloOverlay(this) {
            if (!roundOver) {
                score++
                hud.text = "VOUS : $score   •   ADVERSAIRE : $remoteScore"
                sendNetworkMessage("SCAN:$score")
            }
        }
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(14, 8, 14, 8); background = panel(Color.argb(190, 3, 12, 27), 14f)
        }
        hud = text("VOUS : 0   •   ADVERSAIRE : $remoteScore", 15f, Color.CYAN)
        clock = text("02:00", 17f, Color.WHITE)
        top.addView(hud, LinearLayout.LayoutParams(0, 48, 1f))
        top.addView(clock, LinearLayout.LayoutParams(0, 48, 1f))
        top.addView(button("QUITTER") { showHome() }, LinearLayout.LayoutParams(110, 46))
        root.addView(top, FrameLayout.LayoutParams(-1, 58, Gravity.TOP))
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(10, 8, 10, 8); background = panel(Color.argb(190, 3, 12, 27), 18f)
        }
        controls.addView(button("◉  SCANNER") { overlay.pulse() }, LinearLayout.LayoutParams(150, 54).apply { rightMargin = 10 })
        controls.addView(button("✦  BALISE") { overlay.addMarker() }, LinearLayout.LayoutParams(150, 54))
        root.addView(controls, FrameLayout.LayoutParams(-2, 70, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 12 })
        setContentView(root)
        preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) = openCamera()
            override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                applyPreviewTransform(width, height)
            }
            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
        }
        roundTimer?.cancel()
        roundTimer = object : CountDownTimer(120000, 1000) {
            override fun onTick(ms: Long) {
                seconds = (ms / 1000).toInt()
                clock.text = "%02d:%02d".format(seconds / 60, seconds % 60)
            }
            override fun onFinish() {
                roundOver = true; clock.text = "00:00"
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("MANCHE TERMINÉE")
                    .setMessage("Tu as scanné $score balise(s) en 2 minutes.")
                    .setCancelable(false)
                    .setPositiveButton("REJOUER") { _, _ -> buildCameraGame() }
                    .setNegativeButton("MENU") { _, _ -> showHome() }
                    .show()
            }
        }.start()
    }

    private fun openCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        worker = HandlerThread("CameraPreview").also { it.start() }
        handler = Handler(worker!!.looper)
        try {
            val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
                ?: manager.cameraIdList.first()
            val characteristics = manager.getCameraCharacteristics(id)
            cameraSensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
            cameraLensFacing = characteristics.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val sizes = map?.getOutputSizes(android.graphics.SurfaceTexture::class.java)
            val targetRatio = preview.width.toDouble() / preview.height.coerceAtLeast(1)
            val landscapeSizes = sizes?.filter { size ->
                val ratio = size.width.toDouble() / size.height.coerceAtLeast(1)
                ratio >= 1.5 && ratio <= 2.0 && size.width <= 1920 && size.height <= 1080
            }
            previewSize = landscapeSizes?.maxByOrNull { it.width.toLong() * it.height }
                ?: sizes?.minByOrNull { size ->
                    abs(size.width.toDouble() / size.height.coerceAtLeast(1) - targetRatio) * 1000.0
                }
                ?: Size(preview.width.coerceAtLeast(640), preview.height.coerceAtLeast(480))
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    camera = device
                    val texture = preview.surfaceTexture ?: return
                    val chosen = previewSize ?: Size(preview.width.coerceAtLeast(640), preview.height.coerceAtLeast(480))
                    texture.setDefaultBufferSize(chosen.width, chosen.height)
                    applyPreviewTransform(preview.width, preview.height)
                    val surface = Surface(texture)
                    val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(surface)
                        val afModes = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: intArrayOf()
                        if (afModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                        } else if (afModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)) {
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                        }
                        set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    }
                    device.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(value: CameraCaptureSession) {
                            session = value
                            try { value.setRepeatingRequest(requestBuilder.build(), null, handler) } catch (_: Exception) {}
                        }
                        override fun onConfigureFailed(value: CameraCaptureSession) {}
                    }, handler)
                }
                override fun onDisconnected(device: CameraDevice) { device.close(); camera = null }
                override fun onError(device: CameraDevice, error: Int) { device.close(); camera = null }
            }, handler)
        } catch (e: Exception) {
            Toast.makeText(this, "Caméra indisponible : ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyPreviewTransform(viewWidth: Int, viewHeight: Int) {
        val size = previewSize ?: return
        if (viewWidth <= 0 || viewHeight <= 0) return

        // Aligne le flux Camera2 sur la rotation réelle de l'écran paysage.
        val displayDegrees = when (windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        val facingSign = if (cameraLensFacing == CameraCharacteristics.LENS_FACING_FRONT) -1 else 1
        val rotation = (cameraSensorOrientation - displayDegrees * facingSign + 360) % 360

        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val matrix = Matrix().apply { setRotate(rotation.toFloat(), centerX, centerY) }
        val rotatedBounds = RectF(0f, 0f, size.width.toFloat(), size.height.toFloat())
        matrix.mapRect(rotatedBounds)

        val scale = max(
            viewWidth.toFloat() / rotatedBounds.width().coerceAtLeast(1f),
            viewHeight.toFloat() / rotatedBounds.height().coerceAtLeast(1f)
        )
        matrix.postTranslate(-rotatedBounds.left, -rotatedBounds.top)
        matrix.postScale(scale, scale)
        matrix.postTranslate(
            (viewWidth - rotatedBounds.width() * scale) / 2f,
            (viewHeight - rotatedBounds.height() * scale) / 2f
        )
        preview.setTransform(matrix)
    }

    private fun stopCamera() {
        previewSize = null
        roundTimer?.cancel(); roundTimer = null
        try { session?.close(); camera?.close() } catch (_: Exception) {}
        session = null; camera = null
        worker?.quitSafely(); worker = null; handler = null
    }

    override fun onPause() { stopCamera(); super.onPause() }
    override fun onDestroy() { stopCamera(); closeNetwork(); super.onDestroy() }

    private class HoloOverlay(context: Context, private val onScan: () -> Unit) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private data class Enemy(var x: Float, var y: Float, var energy: Int = 100)
        private val enemies = mutableListOf<Enemy>()
        private var pulse = 0f
        private var scanCharges = 12
        private var hitFlash = 0f
        init { repeat(4) { enemies.add(Enemy(.18f + Random.nextFloat() * .64f, .28f + Random.nextFloat() * .40f)) } }
        fun pulse() {
            if (scanCharges > 0) { scanCharges--; pulse = 1f; invalidate() }
            else Toast.makeText(context, "Plus de charges de scan", Toast.LENGTH_SHORT).show()
        }
        fun addMarker() { if (enemies.size < 7) enemies.add(Enemy(.2f + Random.nextFloat() * .6f, .25f + Random.nextFloat() * .5f)) else Toast.makeText(context, "Toutes les balises sont actives", Toast.LENGTH_SHORT).show(); invalidate() }
        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            // Coins HUD futuristes : repères d'interface, sans masquer la caméra.
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.argb(210, 35, 205, 255)
            val m = 22f; val l = 34f
            c.drawLine(m, m, m + l, m, p); c.drawLine(m, m, m, m + l, p)
            c.drawLine(width - m, m, width - m - l, m, p); c.drawLine(width - m, m, width - m, m + l, p)
            c.drawLine(m, height - m, m + l, height - m, p); c.drawLine(m, height - m, m, height - m - l, p)
            c.drawLine(width - m, height - m, width - m - l, height - m, p); c.drawLine(width - m, height - m, width - m, height - m - l, p)

            // Réticule de scan central : repère visuel, pas un viseur d'arme.
            val cx = width / 2f; val cy = height / 2f
            p.strokeWidth = 2f; p.color = Color.argb(170, 190, 245, 255)
            c.drawCircle(cx, cy, 24f, p)
            c.drawLine(cx - 38f, cy, cx - 29f, cy, p); c.drawLine(cx + 29f, cy, cx + 38f, cy, p)
            c.drawLine(cx, cy - 38f, cx, cy - 29f, p); c.drawLine(cx, cy + 29f, cx, cy + 38f, p)
            p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 11f
            c.drawText("ZONE DE SCAN", cx - 40f, cy + 54f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = Color.argb(70, 90, 220, 255)
            c.drawCircle(cx, cy, 48f, p)

            // Adversaires holographiques fictifs, dessinés au-dessus de la caméra.
            enemies.forEach { enemy ->
                val px = enemy.x * width; val py = enemy.y * height
                p.style = Paint.Style.STROKE; p.strokeWidth = 3.5f; p.color = Color.CYAN
                c.drawCircle(px, py - 31f, 13f, p)
                c.drawRoundRect(px - 13f, py - 15f, px + 13f, py + 25f, 8f, 8f, p)
                c.drawLine(px - 9f, py - 8f, px - 25f, py + 12f, p)
                c.drawLine(px + 9f, py - 8f, px + 25f, py + 12f, p)
                c.drawLine(px - 7f, py + 24f, px - 16f, py + 47f, p)
                c.drawLine(px + 7f, py + 24f, px + 16f, py + 47f, p)
                p.style = Paint.Style.FILL; p.color = Color.argb(190, 0, 20, 35)
                c.drawRoundRect(px - 28f, py - 61f, px + 28f, py - 53f, 4f, 4f, p)
                p.color = if (enemy.energy > 50) Color.GREEN else Color.YELLOW
                c.drawRoundRect(px - 27f, py - 60f, px - 27f + 54f * enemy.energy / 100f, py - 54f, 3f, 3f, p)
                p.color = Color.WHITE; p.textSize = 12f
                c.drawText("HOLO \${enemy.energy}%", px - 29f, py + 64f, p)
            }
            // Icône abstraite d'émetteur d'énergie fictif.
            p.style = Paint.Style.FILL; p.color = Color.argb(190, 4, 20, 42)
            c.drawRoundRect(width - 116f, height - 112f, width - 20f, height - 24f, 16f, 16f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.CYAN
            c.drawRoundRect(width - 95f, height - 88f, width - 40f, height - 56f, 8f, 8f, p)
            c.drawLine(width - 40f, height - 72f, width - 24f, height - 72f, p)
            c.drawLine(width - 78f, height - 56f, width - 78f, height - 39f, p)
            p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 10f
            c.drawText("ÉMETTEUR", width - 91f, height - 10f, p)
            p.style = Paint.Style.FILL; p.color = Color.argb(205, 4, 20, 42)
            c.drawRoundRect(20f, height - 82f, 150f, height - 24f, 12f, 12f, p)
            p.color = Color.CYAN; p.textSize = 11f
            c.drawText("CHARGES SCAN", 30f, height - 58f, p)
            p.color = Color.WHITE; p.textSize = 18f
            c.drawText("$scanCharges / 12", 30f, height - 34f, p)
            if (hitFlash > 0f) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.color = Color.argb((hitFlash * 180).toInt(), 70, 245, 255)
                c.drawCircle(width / 2f, height / 2f, 95f + (1f - hitFlash) * 70f, p)
                hitFlash = (hitFlash - .08f).coerceAtLeast(0f)
                postInvalidateDelayed(30)
            }
            if (pulse > 0f) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.CYAN
                c.drawCircle(width / 2f, height / 2f, 70f + pulse * 90f, p)
                pulse = (pulse - .12f).coerceAtLeast(0f)
                postInvalidateDelayed(30)
            }
        }
        override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
            if (e.action == android.view.MotionEvent.ACTION_DOWN) {
                val hit = enemies.indexOfFirst { enemy ->
                    val dx = e.x - enemy.x * width; val dy = e.y - enemy.y * height
                    dx * dx + dy * dy < 66f * 66f
                }
                if (hit >= 0) {
                    if (scanCharges <= 0) {
                        Toast.makeText(context, "Énergie de scan épuisée", Toast.LENGTH_SHORT).show()
                        return true
                    }
                    scanCharges--
                    val enemy = enemies[hit]
                    enemy.energy = (enemy.energy - 25).coerceAtLeast(0)
                    hitFlash = 1f
                    if (enemy.energy == 0) {
                        enemies.removeAt(hit)
                        onScan()
                        enemies.add(Enemy(.18f + Random.nextFloat() * .64f, .28f + Random.nextFloat() * .40f))
                    }
                    invalidate()
                }
                return true
            }
            return true
        }
    }
}

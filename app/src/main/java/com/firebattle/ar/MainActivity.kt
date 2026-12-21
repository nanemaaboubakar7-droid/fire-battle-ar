package com.firebattle.ar

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.random.Random

class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private var score = 0
    private var roomCode = "4827"
    private lateinit var scoreLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )
        showHome()
    }

    private fun base(): FrameLayout = FrameLayout(this).apply {
        setBackgroundColor(Color.rgb(8, 13, 24))
    }

    private fun label(value: String, size: Float, color: Int = Color.WHITE): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
        }

    private fun actionButton(value: String, onTap: () -> Unit): Button =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(24, 105, 150))
            setOnClickListener { onTap() }
        }

    private fun showHome() {
        root = base()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 12, 28, 12)
        }
        panel.addView(label("FIRE BATTLE", 32f))
        panel.addView(label("HOLOGRAM ARENA  •  MULTIJOUEUR LOCAL", 12f, Color.rgb(74, 211, 255)))
        panel.addView(label("Explore la zone et collecte les orbes lumineux.", 14f, Color.LTGRAY))
        panel.addView(actionButton("CRÉER UNE SALLE") { showLobby(true) },
            LinearLayout.LayoutParams(260, 58).apply { topMargin = 28 })
        panel.addView(actionButton("REJOINDRE UNE SALLE") { askRoomCode() },
            LinearLayout.LayoutParams(260, 58).apply { topMargin = 12 })
        panel.addView(actionButton("ESSAYER LA DÉMO") { startArena() },
            LinearLayout.LayoutParams(260, 58).apply { topMargin = 12 })
        panel.addView(label("Prototype jouable • Mode démo sur cet appareil", 11f, Color.GRAY))
        root.addView(panel, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        setContentView(root)
    }

    private fun showLobby(host: Boolean) {
        root = base()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 16, 24, 16)
        }
        panel.addView(label(if (host) "SALLE CRÉÉE" else "REJOINDRE", 28f))
        panel.addView(label(if (host) "CODE DE SALLE : $roomCode" else "Salle locale", 20f, Color.rgb(74, 211, 255)))
        panel.addView(label("Joueurs : 1 / 4", 16f, Color.LTGRAY))
        panel.addView(label("En attente de la connexion réseau locale.", 12f, Color.GRAY))
        panel.addView(actionButton("LANCER LA DÉMO") { startArena() },
            LinearLayout.LayoutParams(250, 58).apply { topMargin = 24 })
        panel.addView(actionButton("RETOUR") { showHome() },
            LinearLayout.LayoutParams(250, 54).apply { topMargin = 10 })
        root.addView(panel, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        setContentView(root)
    }

    private fun askRoomCode() {
        val field = EditText(this).apply {
            hint = "Code à 4 chiffres"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(this)
            .setTitle("Code de salle")
            .setView(field)
            .setPositiveButton("Continuer") { _, _ ->
                val code = field.text.toString().trim()
                if (code.length == 4) {
                    roomCode = code
                    showLobby(false)
                } else {
                    AlertDialog.Builder(this).setMessage("Entre un code de 4 chiffres.")
                        .setPositiveButton("OK", null).show()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun startArena() {
        score = 0
        root = base()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 8, 18, 8)
        }
        scoreLabel = label("ORBES : 0", 18f, Color.WHITE)
        header.addView(scoreLabel, LinearLayout.LayoutParams(0, 52, 1f))
        header.addView(actionButton("QUITTER") { showHome() },
            LinearLayout.LayoutParams(130, 48))
        root.addView(header, FrameLayout.LayoutParams(-1, 60, Gravity.TOP))
        val arena = OrbArena(this) {
            score++
            scoreLabel.text = "ORBES : $score"
        }
        val arenaParams = FrameLayout.LayoutParams(-1, -1).apply {
            topMargin = 60
            bottomMargin = 12
            leftMargin = 12
            rightMargin = 12
        }
        root.addView(arena, arenaParams)
        val hint = label("TOUCHE LES ORBES HOLOGRAPHIQUES", 12f, Color.rgb(74, 211, 255))
        root.addView(hint, FrameLayout.LayoutParams(-1, 32, Gravity.BOTTOM))
        setContentView(root)
    }

    private class OrbArena(context: android.content.Context, private val onCollect: () -> Unit) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val orbs = mutableListOf<Pair<Float, Float>>()
        private val random = Random(42)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(Color.rgb(13, 23, 38))
            paint.color = Color.rgb(29, 48, 68)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            val step = 56f
            var x = 0f
            while (x < width) { canvas.drawLine(x, 0f, x, height.toFloat(), paint); x += step }
            var y = 0f
            while (y < height) { canvas.drawLine(0f, y, width.toFloat(), y, paint); y += step }
            paint.style = Paint.Style.FILL
            if (orbs.isEmpty()) repeat(8) {
                orbs.add(Pair(70f + random.nextFloat() * (width - 140f).coerceAtLeast(1f),
                    70f + random.nextFloat() * (height - 140f).coerceAtLeast(1f)))
            }
            orbs.forEach { (ox, oy) ->
                paint.color = Color.argb(55, 40, 210, 255)
                canvas.drawCircle(ox, oy, 34f, paint)
                paint.color = Color.rgb(60, 220, 255)
                canvas.drawCircle(ox, oy, 15f, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(ox, oy, 5f, paint)
            }
            paint.color = Color.WHITE
            paint.textSize = 13f
            canvas.drawText("ZONE DE DÉMO", 16f, 24f, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_DOWN) {
                val hit = orbs.indexOfFirst { (x, y) ->
                    val dx = event.x - x
                    val dy = event.y - y
                    dx * dx + dy * dy < 48f * 48f
                }
                if (hit >= 0) {
                    orbs.removeAt(hit)
                    onCollect()
                    invalidate()
                }
                return true
            }
            return true
        }
    }
}

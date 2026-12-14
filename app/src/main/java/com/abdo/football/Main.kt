// Abdo Football v1
package com.abdo.football

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {

    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                try {
                    tts?.language = Locale("ar")
                } catch (e: Exception) {
                }
            }
        }

        val g = GameView(this)
        g.onSpeak = { line: String -> speak(line) }
        setContentView(g)
    }

    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
    }

    private fun speak(line: String) {
        try {
            tts?.speak(line, TextToSpeech.QUEUE_FLUSH, null, "abdo")
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
        }
    }
}

private class Pl(
    var x: Float,
    var y: Float,
    var hx: Float,
    var hy: Float,
    val team: Int,
    val num: Int,
    val gk: Boolean
)

class GameView(context: Context) : View(context) {

    var onSpeak: ((String) -> Unit)? = null

    private val players = ArrayList<Pl>()
    private val field = RectF()

    private var ballX = 0f
    private var ballY = 0f
    private var ballVX = 0f
    private var ballVY = 0f

    private var scoreA = 0
    private var scoreB = 0
    private var timeLeft = MATCH_SECONDS
    private var over = false
    private var started = false

    private var touchX = 0f
    private var touchY = 0f
    private var touching = false
    private var noTouch = 0

    private var flash = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var playerR = 0f
    private var ballR = 0f
    private var goalHalf = 0f

    private val ticker = object : Runnable {
        override fun run() {
            step()
            invalidate()
            postOnAnimation(this)
        }
    }

    init {
        textPaint.typeface = Typeface.DEFAULT_BOLD
        setBackgroundColor(Color.BLACK)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val padX = w * 0.06f
        val padY = h * 0.13f
        field.set(padX, padY, w - padX, h - padY)
        playerR = field.height() * 0.075f
        ballR = field.height() * 0.032f
        goalHalf = field.height() * 0.13f
        resetPositions()
        if (!started) {
            started = true
            postOnAnimation(ticker)
        }
    }

    private fun resetPositions() {
        players.clear()
        val fw = field.width()
        val fh = field.height()
        val xs = floatArrayOf(0.07f, 0.24f, 0.24f, 0.40f, 0.40f)
        val ys = floatArrayOf(0.50f, 0.26f, 0.74f, 0.34f, 0.66f)
        for (i in 0 until 5) {
            val x = field.left + fw * xs[i]
            val y = field.top + fh * ys[i]
            players.add(Pl(x, y, x, y, 0, if (i == 0) 1 else i + 1, i == 0))
        }
        for (i in 0 until 5) {
            val x = field.left + fw * (1f - xs[i])
            val y = field.top + fh * ys[i]
            players.add(Pl(x, y, x, y, 1, if (i == 0) 1 else i + 1, i == 0))
        }
        ballX = field.centerX()
        ballY = field.centerY()
        ballVX = 0f
        ballVY = 0f
    }

    private fun nearestOutfield(team: Int, x: Float, y: Float): Pl? {
        var best: Pl? = null
        var bd = Float.MAX_VALUE
        for (p in players) {
            if (p.team != team || p.gk) continue
            val d = hypot(x - p.x, y - p.y)
            if (d < bd) {
                bd = d
                best = p
            }
        }
        return best
    }

    private fun step() {
        if (field.width() <= 0f) return
        val dt = 0.016f

        if (!over) {
            timeLeft -= dt
            if (timeLeft <= 0f) {
                timeLeft = 0f
                over = true
                when {
                    scoreA > scoreB -> onSpeak?.invoke("الأهلي فاز")
                    scoreB > scoreA -> onSpeak?.invoke("الزمالك فاز")
                    else -> onSpeak?.invoke("انتهت المباراة بالتعادل")
                }
            }
        }
        if (flash > 0f) flash -= dt
        if (noTouch > 0) noTouch--

        val active = nearestOutfield(0, ballX, ballY)
        val chaser = nearestOutfield(1, ballX, ballY)
        val base = field.width() * 0.0045f

        for (p in players) {
            var tx: Float
            var ty: Float
            if (p.gk) {
                tx = p.hx
                ty = ballY.coerceIn(field.top + goalHalf, field.bottom - goalHalf)
            } else if (p === active && !over) {
                tx = if (touching) touchX else p.x
                ty = if (touching) touchY else p.y
            } else if (p === chaser && !over) {
                tx = ballX
                ty = ballY
            } else {
                tx = p.hx + (ballX - field.centerX()) * 0.14f
                ty = p.hy + (ballY - field.centerY()) * 0.14f
            }

            val dx = tx - p.x
            val dy = ty - p.y
            val d = hypot(dx, dy)
            if (d > 2f) {
                val sp = if (p === active) base * 1.2f else base
                val m = min(sp, d)
                p.x += dx / d * m
                p.y += dy / d * m
            }
            p.x = p.x.coerceIn(field.left + playerR, field.right - playerR)
            p.y = p.y.coerceIn(field.top + playerR, field.bottom - playerR)
        }

        if (over) return

        ballX += ballVX
        ballY += ballVY
        ballVX *= 0.985f
        ballVY *= 0.985f
        if (abs(ballVX) < 0.02f) ballVX = 0f
        if (abs(ballVY) < 0.02f) ballVY = 0f

        if (noTouch == 0) {
            for (p in players) {
                val dd = hypot(ballX - p.x, ballY - p.y)
                if (dd < playerR + ballR) {
                    val dir = if (p.team == 0) 1f else -1f
                    ballX = p.x + dir * (playerR + ballR) * 0.9f
                    ballY = p.y
                    ballVX = 0f
                    ballVY = 0f
                }
            }
        }

        val cy = field.centerY()

        if (ballX - ballR < field.left) {
            if (abs(ballY - cy) < goalHalf) {
                goal(1)
                return
            }
            ballX = field.left + ballR
            ballVX = -ballVX * 0.6f
        }
        if (ballX + ballR > field.right) {
            if (abs(ballY - cy) < goalHalf) {
                goal(0)
                return
            }
            ballX = field.right - ballR
            ballVX = -ballVX * 0.6f
        }
        if (ballY - ballR < field.top) {
            ballY = field.top + ballR
            ballVY = -ballVY * 0.6f
        }
        if (ballY + ballR > field.bottom) {
            ballY = field.bottom - ballR
            ballVY = -ballVY * 0.6f
        }
    }

    private fun goal(team: Int) {
        if (team == 0) scoreA++ else scoreB++
        flash = 1.4f
        onSpeak?.invoke(if (team == 0) "جوووول للأهلي" else "جوووول للزمالك")
        resetPositions()
        noTouch = 20
    }

    private fun tryShoot(px: Float, py: Float) {
        val active = nearestOutfield(0, ballX, ballY) ?: return
        val d = hypot(ballX - active.x, ballY - active.y)
        if (d > playerR + ballR * 3.5f) return
        val aimY = py.coerceIn(field.centerY() - goalHalf * 0.85f, field.centerY() + goalHalf * 0.85f)
        val dx = field.right - ballX
        val dy = aimY - ballY
        val dist = hypot(dx, dy)
        if (dist < 1f) return
        val power = field.width() * 0.014f
        ballVX = dx / dist * power
        ballVY = dy / dist * power
        noTouch = 10
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (over) {
            if (event.action == MotionEvent.ACTION_DOWN) {
                scoreA = 0
                scoreB = 0
                timeLeft = MATCH_SECONDS
                over = false
                resetPositions()
            }
            return true
        }
        touchX = event.x
        touchY = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                tryShoot(touchX, touchY)
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (field.width() <= 0f) return
        val fw = field.width()
        val fh = field.height()

        val bands = 8
        for (i in 0 until bands) {
            paint.style = Paint.Style.FILL
            paint.color = if (i % 2 == 0) Color.rgb(46, 125, 50) else Color.rgb(56, 142, 60)
            val bx = field.left + fw * i / bands
            val bw = fw / bands
            canvas.drawRect(bx, field.top, bx + bw, field.bottom, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(3f, fh * 0.006f)
        paint.color = Color.WHITE
        canvas.drawRect(field, paint)
        canvas.drawLine(field.centerX(), field.top, field.centerX(), field.bottom, paint)
        canvas.drawCircle(field.centerX(), field.centerY(), fh * 0.16f, paint)
        val pbw = fw * 0.13f
        val pbh = fh * 0.46f
        canvas.drawRect(field.left, field.centerY() - pbh / 2f, field.left + pbw, field.centerY() + pbh / 2f, paint)
        canvas.drawRect(field.right - pbw, field.centerY() - pbh / 2f, field.right, field.centerY() + pbh / 2f, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        val gw = fw * 0.014f
        canvas.drawRect(field.left - gw, field.centerY() - goalHalf, field.left, field.centerY() + goalHalf, paint)
        canvas.drawRect(field.right, field.centerY() - goalHalf, field.right + gw, field.centerY() + goalHalf, paint)

        val active = nearestOutfield(0, ballX, ballY)

        for (p in players) {
            paint.style = Paint.Style.FILL
            paint.color = if (p.team == 0) Color.rgb(211, 47, 47) else Color.rgb(245, 245, 245)
            canvas.drawCircle(p.x, p.y, playerR, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = max(2f, playerR * 0.18f)
            paint.color = Color.rgb(25, 25, 25)
            canvas.drawCircle(p.x, p.y, playerR, paint)

            if (p === active) {
                paint.color = Color.rgb(255, 235, 59)
                paint.strokeWidth = max(3f, playerR * 0.22f)
                canvas.drawCircle(p.x, p.y, playerR * 1.35f, paint)
            }

            textPaint.textSize = playerR * 1.05f
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = if (p.team == 0) Color.WHITE else Color.rgb(25, 25, 25)
            val ty = p.y - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(p.num.toString(), p.x, ty, textPaint)
        }

        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(ballX, ballY, ballR, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(2f, ballR * 0.3f)
        paint.color = Color.rgb(30, 30, 30)
        canvas.drawCircle(ballX, ballY, ballR, paint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = height * 0.052f
        textPaint.color = Color.WHITE
        canvas.drawText("AHLY  " + scoreA + " - " + scoreB + "  ZAMALEK", width / 2f, field.top * 0.62f, textPaint)

        val mm = (timeLeft / 60).toInt()
        val ss = (timeLeft % 60).toInt()
        val timeStr = String.format(Locale.US, "%d:%02d", mm, ss)
        textPaint.textSize = height * 0.038f
        textPaint.color = Color.rgb(220, 220, 220)
        canvas.drawText(timeStr, width / 2f, field.bottom + (height - field.bottom) * 0.55f, textPaint)

        if (flash > 0f) {
            textPaint.textSize = height * 0.11f
            textPaint.color = Color.rgb(255, 235, 59)
            canvas.drawText("GOAL!", width / 2f, height * 0.5f, textPaint)
        }

        if (over) {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(190, 0, 0, 0)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            textPaint.color = Color.WHITE
            textPaint.textSize = height * 0.085f
            canvas.drawText("انتهت المباراة", width / 2f, height * 0.42f, textPaint)
            textPaint.textSize = height * 0.05f
            canvas.drawText("اضغط لإعادة اللعب", width / 2f, height * 0.58f, textPaint)
        } else if (timeLeft > MATCH_SECONDS - 8f) {
            textPaint.color = Color.rgb(255, 255, 255)
            textPaint.textSize = height * 0.042f
            canvas.drawText("اسحب عشان تجري، وارفع صباعك قريب من الكورة عشان تشوط", width / 2f, field.bottom + (height - field.bottom) * 0.85f, textPaint)
        }
    }

    companion object {
        private const val MATCH_SECONDS = 180f
    }
}

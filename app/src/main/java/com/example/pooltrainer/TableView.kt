package com.example.pooltrainer

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/**
 * Practice table: drag balls to set up a shot, touch anywhere else to aim.
 * Shows cue-ball path, cushion bounces, ghost ball, object-ball path and cue deflection.
 */
class TableView(context: Context) : View(context) {

    private val balls = mutableListOf<PointF>()   // index 0 = cue ball
    private val pockets = mutableListOf<PointF>()
    private val table = RectF()
    private var r = 20f
    private var pocketR = 36f
    private var aim = PointF(1f, 0f)
    private var dragging = -1
    private val bounces = 3

    private fun p(c: Int, stroke: Float = 0f, dash: Boolean = false) = Paint().apply {
        color = c; isAntiAlias = true
        if (stroke > 0f) { strokeWidth = stroke; style = Paint.Style.STROKE }
        if (dash) pathEffect = DashPathEffect(floatArrayOf(22f, 12f), 0f)
    }
    private val rail = p(Color.rgb(92, 52, 26))
    private val felt = p(Color.rgb(18, 112, 64))
    private val hole = p(Color.BLACK)
    private val cue = p(Color.WHITE)
    private val obj = p(Color.rgb(232, 190, 32))
    private val cueLine = p(Color.WHITE, 4f)
    private val objLine = p(Color.YELLOW, 4f, dash = true)
    private val deflect = p(Color.rgb(140, 200, 255), 3f, dash = true)
    private val ghost = p(Color.WHITE, 3f)
    private val sink = p(Color.rgb(80, 255, 120), 4f)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val m = min(w, h) * 0.08f
        var tw = w - 2 * m
        var th = tw / 2
        if (th > h - 2 * m) { th = h - 2 * m; tw = th * 2 }
        val left = (w - tw) / 2; val top = (h - th) / 2
        table.set(left, top, left + tw, top + th)
        r = tw * 0.0127f
        pocketR = r * 1.9f

        pockets.clear()
        for (x in listOf(table.left, table.centerX(), table.right))
            for (y in listOf(table.top, table.bottom)) pockets.add(PointF(x, y))

        if (balls.isEmpty()) {
            balls.add(PointF(table.left + tw * 0.25f, table.centerY()))
            balls.add(PointF(table.left + tw * 0.70f, table.centerY()))
            balls.add(PointF(table.left + tw * 0.75f, table.top + th * 0.30f))
            balls.add(PointF(table.left + tw * 0.60f, table.top + th * 0.75f))
            balls.add(PointF(table.left + tw * 0.85f, table.top + th * 0.60f))
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.rgb(20, 20, 24))
        val b = pocketR * 1.2f
        c.drawRoundRect(RectF(table.left - b, table.top - b, table.right + b, table.bottom + b), b, b, rail)
        c.drawRect(table, felt)
        pockets.forEach { c.drawCircle(it.x, it.y, pocketR, hole) }

        drawPath(c, balls[0], aim, 0, cueLine, true)

        balls.forEachIndexed { i, ball -> c.drawCircle(ball.x, ball.y, r, if (i == 0) cue else obj) }
    }

    private fun drawPath(c: Canvas, start: PointF, dir: PointF, self: Int, paint: Paint, withBalls: Boolean) {
        var pos = PointF(start.x, start.y)
        var d = PointF(dir.x, dir.y)
        repeat(bounces + 1) {
            val (tc, vertical) = cushionHit(pos, d)
            val hit = if (withBalls) ballHit(pos, d, self) else null
            if (hit != null && hit.first < tc) {
                val t = hit.first
                val contact = PointF(pos.x + d.x * t, pos.y + d.y * t)
                c.drawLine(pos.x, pos.y, contact.x, contact.y, paint)
                c.drawCircle(contact.x, contact.y, r, ghost)
                val target = balls[hit.second]
                val n = unit(target.x - contact.x, target.y - contact.y)
                drawPath(c, target, n, hit.second, objLine, false)
                // Stun shot: cue ball leaves along the tangent line (90° rule)
                val dot = d.x * n.x + d.y * n.y
                val tan = unit(d.x - dot * n.x, d.y - dot * n.y)
                if (tan.x != 0f || tan.y != 0f)
                    c.drawLine(contact.x, contact.y, contact.x + tan.x * r * 8, contact.y + tan.y * r * 8, deflect)
                return
            }
            val q = PointF(pos.x + d.x * tc, pos.y + d.y * tc)
            c.drawLine(pos.x, pos.y, q.x, q.y, paint)
            if (pockets.any { hypot(it.x - q.x, it.y - q.y) < pocketR + r * 0.6f }) {
                c.drawCircle(q.x, q.y, r * 1.3f, sink)
                return
            }
            pos = q
            d = if (vertical) PointF(-d.x, d.y) else PointF(d.x, -d.y)
        }
    }

    /** Distance to the nearest cushion along d, and whether it's a side (vertical) cushion. */
    private fun cushionHit(p: PointF, d: PointF): Pair<Float, Boolean> {
        val minX = table.left + r; val maxX = table.right - r
        val minY = table.top + r; val maxY = table.bottom - r
        val tx = when { d.x > 0 -> (maxX - p.x) / d.x; d.x < 0 -> (minX - p.x) / d.x; else -> Float.MAX_VALUE }
        val ty = when { d.y > 0 -> (maxY - p.y) / d.y; d.y < 0 -> (minY - p.y) / d.y; else -> Float.MAX_VALUE }
        return if (tx < ty) max(tx, 0f) to true else max(ty, 0f) to false
    }

    /** First ball the moving ball touches (centres 2r apart), as distance and index. */
    private fun ballHit(p: PointF, d: PointF, skip: Int): Pair<Float, Int>? {
        var best = Float.MAX_VALUE; var idx = -1
        for (i in balls.indices) {
            if (i == skip) continue
            val fx = p.x - balls[i].x; val fy = p.y - balls[i].y
            val b = fx * d.x + fy * d.y
            val disc = b * b - (fx * fx + fy * fy - 4 * r * r)
            if (disc < 0) continue
            val t = -b - sqrt(disc)
            if (t > 0.5f && t < best) { best = t; idx = i }
        }
        return if (idx >= 0) best to idx else null
    }

    private fun unit(x: Float, y: Float): PointF {
        val l = hypot(x, y)
        return if (l < 1e-4f) PointF(0f, 0f) else PointF(x / l, y / l)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = balls.indexOfFirst { hypot(it.x - e.x, it.y - e.y) < r * 2f }
                if (dragging < 0) setAim(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging >= 0) {
                    balls[dragging].set(
                        e.x.coerceIn(table.left + r, table.right - r),
                        e.y.coerceIn(table.top + r, table.bottom - r)
                    )
                } else setAim(e.x, e.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = -1
        }
        invalidate()
        return true
    }

    private fun setAim(x: Float, y: Float) {
        val u = unit(x - balls[0].x, y - balls[0].y)
        if (u.x != 0f || u.y != 0f) aim = u
    }
}

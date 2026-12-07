package org.shppointcap.app.map

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import org.gcap.core.ShpFormat
import org.shppointcap.app.map.MapCanvasView.LineSymbol
import org.shppointcap.app.map.MapCanvasView.MapLayer
import org.shppointcap.app.map.MapCanvasView.PointSymbol
import org.shppointcap.app.map.MapCanvasView.PolySymbol

/** One map view, fixed for the length of a render: centre, scale and size in pixels. */
class RenderView(val e: Double, val n: Double, val scale: Int, val width: Int, val height: Int) {
    /** Ground width of the screen: 500 m at 1:10 000, as [MapCanvasView.windowMeters]. */
    val metresWide = 500.0 * scale / 10000.0
    val metresHigh = metresWide * (height.coerceAtLeast(1).toDouble() / width.coerceAtLeast(1))
    val metresPerPx = metresWide / width.coerceAtLeast(1)

    fun worldToScreen(we: Double, wn: Double, out: FloatArray) {
        out[0] = (width / 2f) + ((we - e) / metresPerPx).toFloat()
        out[1] = (height / 2f) - ((wn - n) / metresPerPx).toFloat()
    }
}

/**
 * Draws one layer's shapes for a [RenderView]. Holds its own paints, so the main thread and the
 * background layer renderer each use their own painter and never share a Paint between threads.
 */
class LayerPainter(private val density: Float, private val scaledDensity: Float) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val polyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B1B1B.toInt(); textSize = 7f * scaledDensity }
    private val dashFx = DashPathEffect(floatArrayOf(8 * density, 6 * density), 0f)
    private val dotFx = DashPathEffect(floatArrayOf(1f, 7 * density), 0f)
    private val shaderCache = mutableMapOf<String, Shader>()
    private val path = Path()
    private val symbolPath = Path()
    private val p1 = FloatArray(2)
    private val p2 = FloatArray(2)

    /**
     * Render [shapes] of [layer] onto [c] for [v]: shapes outside the view are skipped, sub-pixel
     * vertices dropped, labels drawn only on screen.
     */
    fun render(c: Canvas, layer: MapLayer, shapes: List<ShpFormat.Shape>, v: RenderView) {
        val w = v.width.toFloat(); val h = v.height.toFloat()
        val d = density
        val vx0 = v.e - v.metresWide / 2 - 10.0; val vx1 = v.e + v.metresWide / 2 + 10.0
        val vy0 = v.n - v.metresHigh / 2 - 10.0; val vy1 = v.n + v.metresHigh / 2 + 10.0
        val simplifyPx = 1.0f * d
        val strokePx = maxOf(1f, layer.symbolSizeDp * d)
        linePaint.color = layer.borderColor
        linePaint.strokeWidth = strokePx
        linePaint.pathEffect = when (layer.lineSymbol) {
            LineSymbol.DASH -> dashFx
            LineSymbol.DOT -> dotFx
            else -> null
        }
        linePaint.strokeCap = Paint.Cap.ROUND
        pointPaint.color = layer.color
        labelPaint.color = layer.labelColor
        labelPaint.textSize = layer.labelSizeSp * scaledDensity
        for (s in shapes) {
            if (s.xmax < vx0 || s.xmin > vx1 || s.ymax < vy0 || s.ymin > vy1) continue
            for (part in s.parts) {
                path.rewind()
                var first = true
                var prevX = 0f; var prevY = 0f
                for (i in part.indices) {
                    v.worldToScreen(part[i][0], part[i][1], if (first) p1 else p2)
                    val px = if (first) p1[0] else p2[0]
                    val py = if (first) p1[1] else p2[1]
                    if (first) {
                        path.moveTo(px, py)
                        prevX = px; prevY = py
                        first = false
                    } else {
                        val dx = px - prevX; val dy = py - prevY
                        if (dx * dx + dy * dy >= simplifyPx * simplifyPx) {
                            path.lineTo(px, py)
                            prevX = px; prevY = py
                        }
                    }
                }
                if (layer.kind == MapLayer.Kind.LINE) {
                    if (layer.lineSymbol == LineSymbol.DOUBLE_ROAD) {
                        linePaint.color = layer.borderColor
                        linePaint.strokeWidth = strokePx + 2.5f * d
                        linePaint.pathEffect = null
                        c.drawPath(path, linePaint)
                        linePaint.color = 0xFFF7F5F0.toInt()
                        linePaint.strokeWidth = strokePx
                        c.drawPath(path, linePaint)
                    } else {
                        c.drawPath(path, linePaint)
                    }
                } else if (layer.kind == MapLayer.Kind.POLYGON) {
                    path.close()
                    when (layer.polySymbol) {
                        PolySymbol.NOFILL -> { /* border only below */ }
                        PolySymbol.FILL -> {
                            polyFillPaint.shader = null
                            polyFillPaint.color = (layer.color and 0x00FFFFFF) or 0x80000000.toInt()
                            c.drawPath(path, polyFillPaint)
                        }
                        else -> {
                            polyFillPaint.shader = hatchShader(layer.polySymbol, layer.color, strokePx)
                            c.drawPath(path, polyFillPaint)
                            polyFillPaint.shader = null
                        }
                    }
                    linePaint.color = layer.borderColor
                    linePaint.strokeWidth = strokePx
                    linePaint.pathEffect = null
                    c.drawPath(path, linePaint)
                } else {
                    if (part.isNotEmpty()) {
                        v.worldToScreen(part[0][0], part[0][1], p1)
                        drawPointSymbol(c, p1[0], p1[1], layer)
                        if (s.label.isNotEmpty() && p1[0] in 0f..w && p1[1] in 0f..h) {
                            labelPaint.color = layer.labelColor
                            c.drawText(s.label, p1[0] + 7f, p1[1] - 9f, labelHalo)
                            c.drawText(s.label, p1[0] + 7f, p1[1] - 9f, labelPaint)
                        }
                    }
                }
            }
            if (layer.kind == MapLayer.Kind.POLYGON && s.label.isNotEmpty()) {
                v.worldToScreen((s.xmin + s.xmax) / 2.0, (s.ymin + s.ymax) / 2.0, p1)
                if (p1[0] in 0f..w && p1[1] in 0f..h) {
                    labelPaint.color = layer.labelColor
                    c.drawText(s.label, p1[0] + 7f, p1[1] - 9f, labelHalo)
                    c.drawText(s.label, p1[0] + 7f, p1[1] - 9f, labelPaint)
                }
            }
        }
    }

    /** Point symbols: circle (dot), triangle, square, diamond. Size = radius dp. */
    private fun drawPointSymbol(canvas: Canvas, x: Float, y: Float, layer: MapLayer) {
        val r = maxOf(2f, layer.symbolSizeDp * density)
        when (layer.pointSymbol) {
            PointSymbol.CIRCLE -> canvas.drawCircle(x, y, r, pointPaint)
            PointSymbol.SQUARE -> canvas.drawRect(x - r, y - r, x + r, y + r, pointPaint)
            PointSymbol.DIAMOND -> {
                symbolPath.rewind()
                symbolPath.moveTo(x, y - r); symbolPath.lineTo(x + r, y); symbolPath.lineTo(x, y + r)
                symbolPath.lineTo(x - r, y); symbolPath.close()
                canvas.drawPath(symbolPath, pointPaint)
            }
            PointSymbol.TRIANGLE -> {
                symbolPath.rewind()
                symbolPath.moveTo(x, y - r); symbolPath.lineTo(x + r, y + r); symbolPath.lineTo(x - r, y + r)
                symbolPath.close()
                canvas.drawPath(symbolPath, pointPaint)
            }
        }
    }

    /** Repeating hatch/dot tile shader, cached per (pattern, color, width). */
    private fun hatchShader(pattern: PolySymbol, color: Int, widthPx: Float): Shader {
        val key = "$pattern|$color|$widthPx"
        return shaderCache.getOrPut(key) {
            val s = (8 * density).toInt().coerceAtLeast(8)
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1f, widthPx)
                strokeCap = Paint.Cap.ROUND
            }
            val f = s.toFloat()
            when (pattern) {
                PolySymbol.HATCH_45 -> c.drawLine(0f, f, f, 0f, p)
                PolySymbol.HATCH_NEG45 -> c.drawLine(0f, 0f, f, f, p)
                PolySymbol.HATCH_V -> c.drawLine(f / 2f, 0f, f / 2f, f, p)
                PolySymbol.HATCH_H -> c.drawLine(0f, f / 2f, f, f / 2f, p)
                PolySymbol.DOT -> {
                    p.style = Paint.Style.FILL
                    c.drawCircle(f / 2f, f / 2f, maxOf(1.5f, widthPx), p)
                }
                else -> { }
            }
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
}

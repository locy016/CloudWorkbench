package cn.xux.cloudworkbench

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val cycle = 90f
private data class Star(val x: Float, val y: Float, val radius: Float, val phase: Float, val beats: Int)
private data class Meteor(val start: Float, val duration: Float, val x: Float, val y: Float, val dx: Float, val dy: Float, val tailFraction: Float)

private class NightSky(private val seed: Int) {
    private val random = Random(seed)
    val stars = List(196) {
        Star(random.nextFloat(), random.nextFloat(), .45f + random.nextFloat()*1.05f,
            random.nextFloat()*6.28f, random.nextInt(12,39))
    }
    private var lastEpoch = -1
    private var schedule = emptyList<Meteor>()

    fun meteors(epoch: Int): List<Meteor> {
        if (epoch == lastEpoch) return schedule
        val rng = Random(seed + epoch * 31)
        schedule = buildList {
            var start = .9f + rng.nextFloat() * 1.8f
            while (start < cycle - 1.6f) {
                for (cell in (0..8).shuffled(rng)) {
                    if (start >= cycle - 1.6f) break
                    val x = (cell % 3 + .07f + rng.nextFloat() * .86f) / 3
                    val y = (cell / 3 + .07f + rng.nextFloat() * .86f) / 3
                    val angle = rng.nextDouble(0.0, 2 * PI)
                    val reach = .18f + rng.nextFloat() * .28f
                    add(Meteor(start, .70f + rng.nextFloat() * .76f, x, y,
                        reach * cos(angle).toFloat(), reach * sin(angle).toFloat(), .26f + rng.nextFloat() * .20f))
                    start += 3.9f + rng.nextFloat() * 5.7f
                }
            }
        }
        lastEpoch = epoch
        return schedule
    }
}

// NASA Earth Observatory, Blue Marble: Next Generation, July 2004 (MODIS).
// https://science.nasa.gov/earth/earth-observatory/blue-marble-next-generation/base-map/
private class Globe(bitmap: Bitmap) {
    private val meridians = 64
    private val parallels = 40
    private val stride = meridians + 1
    private val positions = FloatArray(stride * (parallels+1) * 2)
    private val uv = FloatArray(positions.size)
    private val baseU = FloatArray(positions.size / 2)
    private val triangles = ShortArray(meridians * parallels * 6)
    private val width = bitmap.width.toFloat()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP)
    }
    // Hardware drawVertices became available in API 29. Older devices rasterize the same mesh offscreen.
    private val buffer = if (Build.VERSION.SDK_INT < 29) createBitmap(384, 384, Bitmap.Config.ARGB_8888) else null
    private val software = buffer?.let { AndroidCanvas(it).apply { translate(192f,192f); scale(191f,191f) } }
    private val destination = android.graphics.RectF(-1f,-1f,1f,1f)
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        var nextIndex = 0
        for (j in 0..parallels) {
            val latitude = PI * (.5 - j.toDouble()/parallels)
            for (i in 0..meridians) {
                val longitude = PI * (i.toDouble()/meridians - .5)
                val n = j*stride+i
                positions[n*2] = (cos(latitude)*sin(longitude)).toFloat()
                positions[n*2+1] = -sin(latitude).toFloat()
                baseU[n] = width*(.5f + (longitude/(2*PI)).toFloat())
                uv[n*2+1] = bitmap.height*j.toFloat()/parallels
                if (i < meridians && j < parallels) {
                    for (v in intArrayOf(n,n+stride,n+1,n+1,n+stride,n+stride+1)) triangles[nextIndex++] = v.toShort()
                }
            }
        }
    }

    fun draw(canvas: AndroidCanvas, center: Offset, radius: Float, seconds: Float) {
        val offset = width*(100f/360f + seconds/cycle)
        for (i in baseU.indices) uv[2*i] = baseU[i] + offset
        canvas.withTranslation(center.x, center.y) {
            scale(radius, radius)
            rotate(-12f)
            val target = software ?: this
            buffer?.eraseColor(android.graphics.Color.TRANSPARENT)
            target.drawVertices(AndroidCanvas.VertexMode.TRIANGLES, positions.size, positions, 0, uv, 0,
                null, 0, triangles, 0, triangles.size, paint)
            if (buffer != null) drawBitmap(buffer, null, destination, blit)
        }
    }
}

@Composable internal fun SearchSky(backdrop: SearchBackdrop, modifier: Modifier) {
    val seed = rememberSaveable { Random.nextInt() }
    val sky = remember(seed) { NightSky(seed) }
    val resources = LocalContext.current.resources
    val dust = remember(resources) { BitmapFactory.decodeResource(resources, R.drawable.search_dust).asImageBitmap() }
    val globe = remember(resources) { Globe(BitmapFactory.decodeResource(resources,R.drawable.search_earth)) }
    val time = rememberInfiniteTransition(label="星空时钟").animateFloat(0f,cycle*360,
        infiniteRepeatable(tween((cycle*360*1000).toInt(), easing=LinearEasing)),label="地球自转")
    val seconds = remember(time) { derivedStateOf { (time.value*24).toInt()/24f } }
    Canvas(modifier.onGloballyPositioned { backdrop.origin = it.positionInRoot() }.drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }.drawWithCache {
        val w=size.width
        val h=size.height
        val center=Offset(w*.5f,h*.34f)
        val radius=minOf(w*.24f,h*.215f)
        val night=Brush.linearGradient(listOf(Color(0xFF07152F),Color(0xFF112C55),Color(0xFF050D22)))
        val nebula=Brush.radialGradient(listOf(Color(0x66375FA6),Color.Transparent),Offset(w*.8f,h*.28f),w*.75f)
        val vignette = Brush.radialGradient(0f to Color.Transparent, .49f to Color.Transparent,
            .78f to Color(0x66030A18), 1f to Color(0xC7020612), center = Offset(.50f,.44f), radius = .67f)
        val dustSize = IntSize((w*1.09f).toInt(), (h*1.09f).toInt())
        val atmosphere=Brush.radialGradient(0f to Color.Transparent,.78f to Color.Transparent,
            .88f to Color(0x6567BDFF),.94f to Color(0x222766B1),1f to Color.Transparent,center=center,radius=radius*1.13f)
        val dusk=Brush.linearGradient(listOf(Color(0x183DA5FF),Color.Transparent,Color(0xA5101A38),Color(0xED050D21)),
            center-Offset(radius*.85f,radius*.6f),center+Offset(radius,radius*.25f))
        val limb=Brush.radialGradient(0f to Color.Transparent,.82f to Color.Transparent,
            .96f to Color(0x3359ADFF),1f to Color(0xB69DDEFF),center=center,radius=radius)
        onDrawBehind {
            val animate=ValueAnimator.areAnimatorsEnabled()
            val elapsed = if (animate) seconds.value else 0f
            val t = elapsed % cycle
            drawRect(night)
            drawRect(nebula)
            val phase = t * (2 * PI / cycle).toFloat()
            drawImage(dust, dstSize = dustSize,
                dstOffset = IntOffset((-w*.045f + w*.016f*sin(phase)).toInt(),
                    (-h*.045f + h*.012f*cos(phase)).toInt()), alpha = .85f)
            sky.stars.forEach { star ->
                val twinkle=.58f+.38f*sin(star.phase+t*star.beats*(2*PI/cycle)).toFloat()
                val depth = star.radius * star.radius
                val pos = Offset(w*star.x + depth*6.dp.toPx()*sin(phase),
                    h*star.y + depth*3.dp.toPx()*cos(phase))
                val r=star.radius.dp.toPx()
                if (star.radius > 1.37f) {
                    drawCircle(Color(0xFF80B8FF).copy(alpha=twinkle*.09f),r*2.8f,pos)
                    drawLine(Color(0xFFAFDFFF).copy(alpha=twinkle*.55f),
                        pos-Offset(r*2.6f,0f),pos+Offset(r*2.6f,0f),r*.40f)
                }
                drawCircle(Color(0xFFE3F4FF).copy(alpha=twinkle),r,pos)
            }
            if (animate) sky.meteors((elapsed / cycle).toInt()).forEach { m ->
                val p=(t-m.start)/m.duration
                if (p in 0f..1f) {
                    val travel = Offset(m.dx, m.dy) * size.minDimension
                    val head = Offset(w*m.x,h*m.y) + travel * (p - .5f)
                    val tail=head-travel*(p.coerceAtMost(m.tailFraction))
                    if (head!=tail) {
                        val glow=sin(PI*p).toFloat()
                        val trail=Brush.linearGradient(listOf(Color.Transparent,Color(0xFFCBEDFF).copy(alpha=glow)),tail,head)
                        drawLine(trail,tail,head,1.5.dp.toPx())
                        drawCircle(Color.White.copy(alpha=glow),1.8.dp.toPx(),head)
                    }
                }
            }
            drawCircle(atmosphere,radius*1.13f,center)
            drawCircle(Color(0xFF153962),radius,center)
            drawIntoCanvas { globe.draw(it.nativeCanvas,center,radius,t) }
            drawCircle(dusk,radius,center)
            drawCircle(limb,radius,center)
            drawCircle(Color(0x66BEEAFF),radius,center,style=Stroke(.8.dp.toPx()))
            withTransform({ scale(w, h, Offset.Zero) }) { drawRect(vignette, size = Size(1f, 1f)) }
        }
    }) {}
}

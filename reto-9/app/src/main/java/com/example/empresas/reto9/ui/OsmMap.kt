package com.example.empresas.reto9.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.empresas.reto9.R
import com.example.empresas.reto9.data.GeoBox
import com.example.empresas.reto9.data.LatLon
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.Projection
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon

private val DEFAULT_VIEW = LatLon(4.6097, -74.0817) // Bogotá, hasta que haya un centro
private const val DEFAULT_ZOOM = 6.0
private const val BOX_PADDING_PX = 48
private const val MIN_LABEL_ZOOM = 14.0
private const val MAX_LABEL_WIDTH_DP = 140f
private const val PIN_TIP_ANCHOR = 22f / 24f // La punta de ic_map_pin está en y=22 de 24

private const val CENTER_COLOR = 0xFF1565C0.toInt()
const val COMPANY_COLOR = 0xFF6A1B9A.toInt()

data class MapPin(val name: String, val location: LatLon, val color: Int, val onClick: () -> Unit)

/** Envuelve el MapView de osmdroid: atiende su ciclo de vida y redibuja lo que cambie. */
@Composable
fun OsmMap(
    center: LatLon?,
    radiusKm: Int,
    pins: List<MapPin>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val map = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(DEFAULT_ZOOM)
            controller.setCenter(DEFAULT_VIEW.toGeoPoint())
        }
    }

    DisposableEffect(lifecycle, map) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        // El MapView libera sus recursos solo al salir de la ventana
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(map, center, radiusKm, pins) {
        map.showContent(center, radiusKm, pins)
    }
    LaunchedEffect(map, center, radiusKm) {
        if (center != null) map.frame(center, radiusKm)
    }

    // Compose no recorta las vistas embebidas y osmdroid dibuja teselas fuera de sus límites
    AndroidView(factory = { map }, modifier = modifier.clipToBounds())
}

private fun MapView.showContent(center: LatLon?, radiusKm: Int, pins: List<MapPin>) {
    overlays.clear()
    if (center != null) overlays += radiusCircle(center, radiusKm)
    val icons = mutableMapOf<Int, Drawable>()
    // Lo último se dibuja encima, y los primeros de la lista son los más importantes
    pins.asReversed().forEach { pin ->
        val marker = Marker(this).apply {
            position = pin.location.toGeoPoint()
            title = pin.name
            icon = icons.getOrPut(pin.color) { pinIcon(context, pin.color) }
            setAnchor(Marker.ANCHOR_CENTER, PIN_TIP_ANCHOR)
            setInfoWindow(null)
            setOnMarkerClickListener { _, _ ->
                pin.onClick()
                true
            }
        }
        overlays += marker
    }
    // Si el centro es una empresa, su propio pin ya lo marca
    if (center != null && pins.none { it.location == center }) overlays += Marker(this).apply {
        position = center.toGeoPoint()
        icon = pinIcon(context, CENTER_COLOR)
        setAnchor(Marker.ANCHOR_CENTER, PIN_TIP_ANCHOR)
        setInfoWindow(null)
        setOnMarkerClickListener { _, _ -> true }
    }
    overlays += LabelsOverlay(context, pins)
    // Exigido por la licencia de los datos de OpenStreetMap
    overlays += CopyrightOverlay(context)
    invalidate()
}

private fun MapView.frame(center: LatLon, radiusKm: Int) {
    val box = GeoBox.around(center, radiusKm * 1_000.0)
    // Sin medidas no se puede calcular el zoom: se espera al primer layout
    doOnLayout {
        zoomToBoundingBox(BoundingBox(box.north, box.east, box.south, box.west), true, BOX_PADDING_PX)
    }
}

private fun radiusCircle(center: LatLon, radiusKm: Int) = Polygon().apply {
    val origin = center.toGeoPoint()
    points = (0 until 360 step 5).map { origin.destinationPoint(radiusKm * 1_000.0, it.toDouble()) }
    fillPaint.color = 0x221565C0
    outlinePaint.color = CENTER_COLOR
    outlinePaint.strokeWidth = 3f
    // Por defecto el círculo se queda con cualquier toque dentro de él
    setOnClickListener { _, _, _ -> false }
}

private fun pinIcon(context: Context, color: Int): Drawable =
    ContextCompat.getDrawable(context, R.drawable.ic_map_pin)!!.mutate().apply { setTint(color) }

private fun LatLon.toGeoPoint() = GeoPoint(lat, lon)

/**
 * Escribe el nombre bajo cada marcador cuando el zoom deja espacio para leerlo. Si un nombre
 * pisa a otro ya escrito se omite: al acercarse aparece, y tocar el marcador siempre lo muestra.
 */
private class LabelsOverlay(context: Context, pins: List<MapPin>) : Overlay() {

    private class Label(val position: GeoPoint, val text: String, val halfWidth: Float)

    private val metrics = context.resources.displayMetrics
    private val textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, metrics)
    private val fill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textAlign = Paint.Align.CENTER
        textSize = this@LabelsOverlay.textSize
    }
    private val halo = Paint(fill).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = this@LabelsOverlay.textSize / 4
    }
    private val labels = pins.map { pin ->
        val maxWidth = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, MAX_LABEL_WIDTH_DP, metrics)
        val text = TextUtils.ellipsize(pin.name, fill, maxWidth, TextUtils.TruncateAt.END).toString()
        Label(pin.location.toGeoPoint(), text, fill.measureText(text) / 2)
    }
    private val point = Point()
    private val taken = mutableListOf<RectF>()

    override fun draw(canvas: Canvas, projection: Projection) {
        if (projection.zoomLevel < MIN_LABEL_ZOOM) return
        taken.clear()
        labels.forEach { label ->
            projection.toPixels(label.position, point)
            val y = point.y + textSize * 1.2f
            val box = RectF(point.x - label.halfWidth, y - textSize, point.x + label.halfWidth, y + textSize / 4)
            if (taken.any { RectF.intersects(it, box) }) return@forEach
            taken += box
            canvas.drawText(label.text, point.x.toFloat(), y, halo)
            canvas.drawText(label.text, point.x.toFloat(), y, fill)
        }
    }
}
